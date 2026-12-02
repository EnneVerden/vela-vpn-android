package main

import (
	"context"
	"crypto/ecdh"
	"crypto/rand"
	"crypto/tls"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"github.com/miekg/dns"
	"github.com/sagernet/gvisor/pkg/tcpip"
	"github.com/sagernet/gvisor/pkg/tcpip/adapters/gonet"
	"github.com/sagernet/gvisor/pkg/tcpip/link/fdbased"
	"github.com/sagernet/gvisor/pkg/tcpip/network/ipv4"
	"github.com/sagernet/gvisor/pkg/tcpip/network/ipv6"
	"github.com/sagernet/gvisor/pkg/tcpip/stack"
	box "github.com/sagernet/sing-box"
	tun "github.com/sagernet/sing-tun"
	"golang.org/x/sys/unix"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"strconv"
	"strings"
	"testing"
	"time"
)

func testKeys(t *testing.T) (string, string) {
	t.Helper()
	key, err := ecdh.X25519().GenerateKey(rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	return base64.StdEncoding.EncodeToString(key.Bytes()), base64.StdEncoding.EncodeToString(key.PublicKey().Bytes())
}

func startTestBox(t *testing.T, c obj, fd int) *box.Box {
	t.Helper()
	blob, err := json.Marshal(c)
	if err != nil {
		t.Fatal(err)
	}
	b, err := openEngine(engineContext(&phonePlatform{tunFD: fd}), blob)
	if err != nil {
		t.Fatal(err)
	}
	return b
}

// A socket pair carries raw IP datagrams in place of the VpnService file
// descriptor. The client runs the production TUN, rules and WG endpoint.
func TestSharedDestination(t *testing.T) {
	// gVisor correctly rejects loopback destinations arriving on a TUN.
	interfaces, err := net.InterfaceAddrs()
	if err != nil {
		t.Fatal(err)
	}
	var destination netip.Addr
	for _, addr := range interfaces {
		prefix, e := netip.ParsePrefix(addr.String())
		if e == nil && prefix.Addr().Is4() && prefix.Addr().IsGlobalUnicast() {
			destination = prefix.Addr()
			break
		}
	}
	if !destination.IsValid() {
		t.Fatal("requires a local non-loopback IPv4 interface")
	}
	listener, err := net.Listen("tcp4", net.JoinHostPort(destination.String(), "0"))
	if err != nil {
		t.Fatal(err)
	}
	defer listener.Close()
	echo := &http.Server{Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		host, _, _ := net.SplitHostPort(r.RemoteAddr)
		fmt.Fprint(w, host)
	})}
	go echo.Serve(listener)
	defer echo.Close()
	udp, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	if err != nil {
		t.Fatal(err)
	}
	port := udp.LocalAddr().(*net.UDPAddr).Port
	udp.Close()
	clientSecret, clientPublic := testKeys(t)
	peerSecret, peerPublic := testKeys(t)
	dnsSock, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	dnsSource := make(chan string, 1)
	resolver := &dns.Server{PacketConn: dnsSock, Handler: dns.HandlerFunc(func(w dns.ResponseWriter, r *dns.Msg) {
		src, _, _ := net.SplitHostPort(w.RemoteAddr().String())
		dnsSource <- src
		reply := new(dns.Msg)
		reply.SetReply(r)
		reply.Answer = []dns.RR{&dns.A{Hdr: dns.RR_Header{Name: r.Question[0].Name, Rrtype: dns.TypeA, Class: dns.ClassINET, Ttl: 5}, A: net.ParseIP(destination.String())}}
		w.WriteMsg(reply)
	})}
	go resolver.ActivateAndServe()
	defer resolver.Shutdown()
	server := startTestBox(t, obj{
		"log":       obj{"disabled": true},
		"dns":       obj{"servers": []obj{{"type": "udp", "tag": "dns", "server": "127.0.0.1"}}},
		"endpoints": []obj{{"type": "wireguard", "tag": "server", "address": []string{"10.85.0.1/32", "fd85::1/128"}, "private_key": peerSecret, "listen_port": port, "peers": []obj{{"public_key": clientPublic, "allowed_ips": []string{"10.85.0.2/32", "fd85::2/128"}}}}},
		"outbounds": []obj{{"type": "direct", "tag": "server-egress", "inet4_bind_address": "127.0.0.2"}},
		"route":     obj{"final": "server-egress", "rules": []obj{{"ip_cidr": "2001:db8::11/128", "network": "tcp", "action": "route", "outbound": "server-egress", "override_address": destination.String(), "override_port": listener.Addr().(*net.TCPAddr).Port}, {"port": 53, "network": "udp", "action": "route", "outbound": "server-egress", "override_address": "127.0.0.1", "override_port": dnsSock.LocalAddr().(*net.UDPAddr).Port}}},
	}, -1)
	defer func() {
		if server != nil {
			server.Close()
		}
	}()
	raw := fmt.Sprintf("[Interface]\nPrivateKey=%s\nAddress=10.85.0.2/32\n[Peer]\nPublicKey=%s\nEndpoint=127.0.0.1:%d\nAllowedIPs=0.0.0.0/0", clientSecret, peerPublic, port)
	p, err := parseProfile(raw)
	if err != nil {
		t.Fatal(err)
	}
	c, err := p.config("127.0.0.1", []domainRule{{"ozon.by", true}, {"exact.test", false}})
	if err != nil {
		t.Fatal(err)
	}
	fds, err := unix.Socketpair(unix.AF_UNIX, unix.SOCK_DGRAM|unix.SOCK_NONBLOCK, 0)
	if err != nil {
		t.Fatal(err)
	}
	defer unix.Close(fds[0])
	defer unix.Close(fds[1])
	client := startTestBox(t, c, fds[0])
	defer func() {
		if client != nil {
			client.Close()
		}
	}()
	link, err := fdbased.New(&fdbased.Options{FDs: []int{fds[1]}, MTU: 1420, ProcessorsPerChannel: 1})
	if err != nil {
		t.Fatal(err)
	}
	phone, err := tun.NewGVisorStackWithOptions(link, stack.NICOptions{}, false)
	if err != nil {
		t.Fatal(err)
	}
	defer phone.Close()
	phoneAddr := tun.AddressFromAddr(netip.MustParseAddr("172.30.255.1"))
	if e := phone.AddProtocolAddress(tun.DefaultNIC, tcpip.ProtocolAddress{Protocol: ipv4.ProtocolNumber, AddressWithPrefix: phoneAddr.WithPrefix()}, stack.AddressProperties{}); e != nil {
		t.Fatal(e)
	}
	target := tcpip.FullAddress{NIC: tun.DefaultNIC, Addr: tun.AddressFromAddr(destination), Port: uint16(listener.Addr().(*net.TCPAddr).Port)}
	httpClient := &http.Client{Timeout: 4 * time.Second, Transport: &http.Transport{DisableKeepAlives: true, DialContext: func(ctx context.Context, _, _ string) (net.Conn, error) {
		return gonet.DialContextTCP(ctx, phone, target, ipv4.ProtocolNumber)
	}}}
	request := func(host string) (string, error) {
		resp, err := httpClient.Get("http://" + host + "/")
		if err != nil {
			return "", err
		}
		defer resp.Body.Close()
		b, err := io.ReadAll(resp.Body)
		return string(b), err
	}
	for _, pair := range [][2]string{{"ozon.by", destination.String()}, {"img.ozon.by", destination.String()}, {"fakeozon.by", "127.0.0.2"}, {"exact.test", destination.String()}, {"sub.exact.test", "127.0.0.2"}, {"127.0.0.1", "127.0.0.2"}} {
		source, err := request(pair[0])
		if err != nil || source != pair[1] {
			t.Fatalf("%s got %q (%v), want %s", pair[0], source, err, pair[1])
		}
		t.Logf("%s -> observed source %s", pair[0], source)
	}
	// A cold application may finish initializing HTTP after TCP is established.
	late, err := gonet.DialContextTCP(context.Background(), phone, target, ipv4.ProtocolNumber)
	if err != nil {
		t.Fatal(err)
	}
	late.SetDeadline(time.Now().Add(5 * time.Second))
	time.Sleep(650 * time.Millisecond)
	fmt.Fprint(late, "GET / HTTP/1.0\r\nHost: img.ozon.by\r\n\r\n")
	lateBody, err := io.ReadAll(late)
	late.Close()
	if err != nil || !strings.HasSuffix(string(lateBody), destination.String()) {
		t.Fatal("late HTTP Host did not take the direct route", err)
	}

	// TLS uses the same packet path, with SNI carrying the recognized name.
	secure := httptest.NewUnstartedServer(echo.Handler)
	secure.Listener.Close()
	secure.Listener, err = net.Listen("tcp4", net.JoinHostPort(destination.String(), "0"))
	if err != nil {
		t.Fatal(err)
	}
	secure.StartTLS()
	defer secure.Close()
	pool := x509.NewCertPool()
	pool.AddCert(secure.Certificate())
	for _, pair := range [][2]string{{"ozon.by", destination.String()}, {"other.test", "127.0.0.2"}} {
		dialTarget := target
		dialTarget.Port = uint16(secure.Listener.Addr().(*net.TCPAddr).Port)
		ctx, cancel := context.WithTimeout(context.Background(), 4*time.Second)
		rawConn, e := gonet.DialContextTCP(ctx, phone, dialTarget, ipv4.ProtocolNumber)
		if e != nil {
			cancel()
			t.Fatal(e)
		}
		// The httptest cert is pinned here; the synthetic SNI is the test input.
		conn := tls.Client(rawConn, &tls.Config{ServerName: pair[0], InsecureSkipVerify: true, VerifyConnection: func(cs tls.ConnectionState) error {
			_, e := cs.PeerCertificates[0].Verify(x509.VerifyOptions{Roots: pool})
			return e
		}})
		e = conn.HandshakeContext(ctx)
		cancel()
		if e != nil {
			conn.Close()
			t.Fatal(e)
		}
		fmt.Fprintf(conn, "GET / HTTP/1.0\r\nHost: %s\r\n\r\n", pair[0])
		data, e := io.ReadAll(conn)
		conn.Close()
		if e != nil || !strings.HasSuffix(string(data), pair[1]) {
			t.Fatal("TLS source mismatch", pair[0], e)
		}
	}
	dnsTarget := tcpip.FullAddress{NIC: tun.DefaultNIC, Addr: tun.AddressFromAddr(netip.MustParseAddr("10.85.0.53")), Port: 53}
	udpConn, e := gonet.DialUDP(phone, nil, &dnsTarget, ipv4.ProtocolNumber)
	if e != nil {
		t.Fatal(e)
	}
	dc := &dns.Conn{Conn: udpConn}
	defer dc.Close()
	dc.SetDeadline(time.Now().Add(4 * time.Second))
	msg := new(dns.Msg)
	msg.SetQuestion("ozon.by.", dns.TypeA)
	if e = dc.WriteMsg(msg); e != nil {
		t.Fatal(e)
	}
	reply, e := dc.ReadMsg()
	if e != nil || len(reply.Answer) != 1 {
		t.Fatal("protected DNS", e)
	}
	if src := <-dnsSource; src != "127.0.0.2" {
		t.Fatalf("DNS leaked via %s", src)
	}
	addr6 := tun.AddressFromAddr(netip.MustParseAddr("fd7a:7665:6c61::1"))
	if e := phone.AddProtocolAddress(tun.DefaultNIC, tcpip.ProtocolAddress{Protocol: ipv6.ProtocolNumber, AddressWithPrefix: addr6.WithPrefix()}, stack.AddressProperties{}); e != nil {
		t.Fatal(e)
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Second)
	defer cancel()
	dst6 := tcpip.FullAddress{NIC: tun.DefaultNIC, Addr: tun.AddressFromAddr(netip.MustParseAddr("2001:db8::11")), Port: 443}
	if c, e := gonet.DialContextTCP(ctx, phone, dst6, ipv6.ProtocolNumber); e == nil {
		c.Close()
		t.Fatal("IPv6 connection on IPv4-only profile")
	}
	// Reconfigure the same capture descriptor with a dual-stack profile.
	// The local peer maps the synthetic v6 destination to the source reporter.
	client.Close()
	client = nil
	dualRaw := strings.Replace(raw, "Address=10.85.0.2/32", "Address=10.85.0.2/32,fd85::2/128", 1) + ",::/0"
	dual, err := parseProfile(dualRaw)
	if err != nil || !dual.ipv6 {
		t.Fatalf("dual stack profile: %v", err)
	}
	dualConfig, err := dual.config("127.0.0.1", []domainRule{{"ozon.by", true}})
	if err != nil {
		t.Fatal(err)
	}
	client = startTestBox(t, dualConfig, fds[0])
	v6Client := &http.Client{Timeout: 4 * time.Second, Transport: &http.Transport{DisableKeepAlives: true, DialContext: func(ctx context.Context, _, _ string) (net.Conn, error) {
		return gonet.DialContextTCP(ctx, phone, dst6, ipv6.ProtocolNumber)
	}}}
	v6Reply, err := v6Client.Get("http://inside.test/")
	if err != nil {
		t.Fatal("IPv6 over WireGuard", err)
	}
	v6Body, err := io.ReadAll(v6Reply.Body)
	v6Reply.Body.Close()
	if err != nil || string(v6Body) != "127.0.0.2" {
		t.Fatalf("wrong IPv6 exit %q (%v)", v6Body, err)
	}
	t.Log("IPv6 request arrived through the WireGuard peer")

	server.Close()
	server = nil
	if _, err = request("other.test"); err == nil {
		t.Fatal("tunneled connection escaped after peer loss")
	}
	if got, err := request("ozon.by"); err != nil || got != destination.String() {
		t.Fatal("direct path after peer loss", got, err)
	}
}

func TestProfileValidation(t *testing.T) {
	key, pub := testKeys(t)
	base := "[Interface]\nPrivateKey=" + key + "\nAddress=10.8.0.2/32\n[Peer]\nPublicKey=" + pub + "\nEndpoint=[2001:db8::1]:51820\nAllowedIPs=0.0.0.0/0"
	for i, raw := range []string{base, strings.ReplaceAll(base, "0.0.0.0/0", "0.0.0.0/1,128.0.0.0/1")} {
		t.Run("valid"+strconv.Itoa(i), func(t *testing.T) {
			p, e := parseProfile(raw)
			if e != nil || p.ipv6 {
				t.Fatalf("invalid result %v", e)
			}
			if strings.Contains(string(p.info()), key) {
				t.Fatal("key in metadata")
			}
		})
	}
	for _, raw := range []string{strings.ReplaceAll(base, "0.0.0.0/0", "10.0.0.0/8"), base + "\n[Peer]", base + "\nPostUp=example", strings.ReplaceAll(base, key, "private-example")} {
		if _, e := parseProfile(raw); e == nil {
			t.Fatal("accepted incompatible configuration")
		}
	}
}
