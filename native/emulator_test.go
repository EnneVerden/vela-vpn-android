package main

import (
	"encoding/json"
	"fmt"
	"github.com/miekg/dns"
	"net"
	"net/http"

	"os"
	"path/filepath"
	"testing"
	"time"
)

// Optional local peer for a disposable Android Studio emulator. It can reach
// only the source reporter and synthetic DNS responder on this computer.
func TestEmulatorPeer(t *testing.T) {
	dir := os.Getenv("VELA_DEVICE_LAB")
	if dir == "" {
		t.Skip("set VELA_DEVICE_LAB for the interactive emulator fixture")
	}
	if err := os.MkdirAll(dir, 0700); err != nil {
		t.Fatal(err)
	}
	const target = "10.0.2.2" // Android Emulator alias for host loopback
	httpLn, err := net.Listen("tcp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	httpPort := httpLn.Addr().(*net.TCPAddr).Port
	report := &http.Server{ReadHeaderTimeout: 5 * time.Second, Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		host, _, _ := net.SplitHostPort(r.RemoteAddr)
		fmt.Fprintln(w, host)
	})}
	go report.Serve(httpLn)
	defer report.Close()
	dnsLn, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	resolver := &dns.Server{PacketConn: dnsLn, Handler: dns.HandlerFunc(func(w dns.ResponseWriter, r *dns.Msg) {
		m := new(dns.Msg)
		m.SetReply(r)
		for _, q := range r.Question {
			if q.Qtype == dns.TypeA {
				m.Answer = append(m.Answer, &dns.A{Hdr: dns.RR_Header{Name: q.Name, Rrtype: dns.TypeA, Class: dns.ClassINET, Ttl: 5}, A: net.ParseIP(target)})
			}
		}
		w.WriteMsg(m)
	})}
	go resolver.ActivateAndServe()
	defer resolver.Shutdown()
	udp, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	port := udp.LocalAddr().(*net.UDPAddr).Port
	udp.Close()
	cli, cliPub := testKeys(t)
	srv, srvPub := testKeys(t)
	peer := startTestBox(t, obj{
		"log":       obj{"disabled": true},
		"dns":       obj{"servers": []obj{{"type": "udp", "tag": "dns", "server": "127.0.0.1"}}},
		"endpoints": []obj{{"type": "wireguard", "tag": "server", "address": []string{"10.85.0.1/32"}, "private_key": srv, "listen_port": port, "peers": []obj{{"public_key": cliPub, "allowed_ips": []string{"10.85.0.2/32"}}}}},
		"outbounds": []obj{{"type": "direct", "tag": "reporter", "inet4_bind_address": "127.0.0.2"}},
		"route": obj{"final": "reporter", "rules": []obj{
			{"network": "udp", "ip_cidr": "10.85.0.53/32", "port": 53, "action": "route", "outbound": "reporter", "override_address": "127.0.0.1", "override_port": dnsLn.LocalAddr().(*net.UDPAddr).Port},
			{"network": "tcp", "ip_cidr": target + "/32", "port": httpPort, "action": "route", "outbound": "reporter", "override_address": "127.0.0.1"}, {"action": "reject"},
		}},
	}, -1)
	defer peer.Close()
	conf := fmt.Sprintf("[Interface]\nPrivateKey = %s\nAddress = 10.85.0.2/32\nDNS = 10.85.0.53\n[Peer]\nPublicKey = %s\nEndpoint = 10.0.2.2:%d\nAllowedIPs = 0.0.0.0/0\n", cli, srvPub, port)
	if err = os.WriteFile(filepath.Join(dir, "Vela-lab.conf"), []byte(conf), 0600); err != nil {
		t.Fatal(err)
	}
	info, _ := json.Marshal(obj{"reporter": target, "port": httpPort, "peer_exit": "127.0.0.2", "direct_exit": "127.0.0.1"})
	if err = os.WriteFile(filepath.Join(dir, "probe.json"), info, 0600); err != nil {
		t.Fatal(err)
	}
	for {
		if _, err = os.Stat(filepath.Join(dir, "stop")); err == nil {
			return
		}
		time.Sleep(time.Second)
	}
}
