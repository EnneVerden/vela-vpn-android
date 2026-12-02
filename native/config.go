package main

import (
	"encoding/json"
	"errors"
	"net/netip"
)

type obj = map[string]any
type domainRule struct {
	Name       string `json:"name"`
	Subdomains bool   `json:"subdomains"`
}

const tun4 = "172.30.255.1/30"
const tun6 = "fd7a:7665:6c61::1/126"

// DNS servers come from the Android link configuration. Captured DNS takes
// the WireGuard route even if the request contains an excluded name.
func (p *profile) config(endpointIP string, domains []domainRule) (obj, error) {
	if _, err := netip.ParseAddr(endpointIP); err != nil {
		return nil, errors.New("Endpoint bootstrap failed.")
	}
	peer := obj{"address": endpointIP, "port": p.port, "public_key": p.public, "allowed_ips": p.routes, "persistent_keepalive_interval": p.keepalive}
	if p.psk != "" {
		peer["pre_shared_key"] = p.psk
	}
	rules := []obj{}
	if !p.ipv6 {
		rules = append(rules, obj{"ip_version": 6, "action": "reject"})
	}
	rules = append(rules, obj{"port": 53, "action": "route", "outbound": "wg"})
	var exact, suffix []string
	for _, d := range domains {
		name, err := domainName(d.Name)
		if err != nil {
			return nil, err
		}
		if d.Subdomains {
			suffix = append(suffix, name)
		} else {
			exact = append(exact, name)
		}
	}
	if len(domains) > 0 {
		rules = append(rules, obj{"action": "sniff", "sniffer": []string{"http", "tls", "quic"}, "timeout": "3s"})
		if len(exact) > 0 {
			rules = append(rules, obj{"domain": exact, "action": "route", "outbound": "direct"})
		}
		if len(suffix) > 0 {
			rules = append(rules, obj{"domain_suffix": suffix, "action": "route", "outbound": "direct"})
		}
	}
	return obj{
		"log":       obj{"disabled": true},
		"dns":       obj{"servers": []obj{{"type": "udp", "tag": "protected", "server": p.dns[0], "detour": "wg"}}, "final": "protected"},
		"inbounds":  []obj{{"type": "tun", "tag": "phone", "address": []string{tun4, tun6}, "stack": "gvisor", "mtu": p.mtu, "dns_mode": "disabled"}},
		"endpoints": []obj{{"type": "wireguard", "tag": "wg", "address": p.addresses, "private_key": p.secret, "peers": []obj{peer}, "listen_port": p.listen, "mtu": p.mtu, "workers": 2}},
		"outbounds": []obj{{"type": "direct", "tag": "direct"}},
		"route":     obj{"rules": rules, "final": "wg", "default_domain_resolver": "protected"},
	}, nil
}

func (p *profile) info() []byte {
	data, _ := json.Marshal(obj{"host": p.host, "mtu": p.mtu, "dns": p.dns, "ipv6": p.ipv6})
	return data
}
