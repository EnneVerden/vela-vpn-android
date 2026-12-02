package main

import (
	"encoding/base64"
	"errors"
	"fmt"
	"go4.org/netipx"
	"golang.org/x/net/idna"
	"net"
	"net/netip"
	"strconv"
	"strings"
)

type profile struct {
	addresses, routes, dns       []string
	secret, public, psk, host    string
	port, listen, keepalive, mtu int
	ipv6                         bool
}

func number(s string, min, max int) (int, error) {
	n, err := strconv.Atoi(s)
	if err != nil || n < min || n > max {
		return 0, errors.New("number outside the supported range")
	}
	return n, nil
}

func key(s string) (string, error) {
	b, err := base64.StdEncoding.Strict().DecodeString(s)
	if err != nil || len(b) != 32 {
		return "", errors.New("expected a 32-byte WireGuard key in Base64")
	}
	for _, v := range b {
		if v != 0 {
			return s, nil
		}
	}
	return "", errors.New("an all-zero key is invalid")
}

func domainName(input string) (string, error) {
	invalid := errors.New("Enter a domain such as ozon.by.")
	s, err := idna.Lookup.ToASCII(strings.ToLower(strings.TrimSuffix(strings.TrimSpace(input), ".")))
	if err != nil || len(s) > 253 || !strings.Contains(s, ".") || net.ParseIP(s) != nil {
		return "", invalid
	}
	numeric := true
	for _, ch := range s {
		if ch != '.' && (ch < '0' || ch > '9') {
			numeric = false
		}
	}
	if numeric {
		return "", invalid
	}
	for _, label := range strings.Split(s, ".") {
		if len(label) == 0 || len(label) > 63 || label[0] == '-' || label[len(label)-1] == '-' {
			return "", invalid
		}
		for _, c := range label {
			if !(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '-') {
				return "", invalid
			}
		}
	}
	return s, nil
}

func parseProfile(raw string) (*profile, error) {
	p := &profile{mtu: 1420}
	sections := map[string]bool{}
	seen := map[string]bool{}
	section := ""
	for i, line := range strings.Split(strings.TrimPrefix(raw, "\ufeff"), "\n") {
		line = strings.TrimSpace(strings.SplitN(line, "#", 2)[0])
		if line == "" {
			continue
		}
		if strings.HasPrefix(line, "[") {
			section = strings.ToLower(line)
			if section != "[interface]" && section != "[peer]" {
				return nil, fmt.Errorf("Line %d: unexpected section.", i+1)
			}
			if sections[section] {
				return nil, errors.New("Use one Interface and one Peer per profile.")
			}
			sections[section] = true
			continue
		}
		k, v, ok := strings.Cut(line, "=")
		k = strings.ToLower(strings.TrimSpace(k))
		v = strings.TrimSpace(v)
		if !ok || section == "" || v == "" {
			return nil, fmt.Errorf("Line %d: expected a setting with a value.", i+1)
		}
		field := section + k
		if seen[field] && k != "address" && k != "allowedips" && k != "dns" {
			return nil, fmt.Errorf("Line %d: duplicate setting.", i+1)
		}
		seen[field] = true
		var err error
		switch field {
		case "[interface]privatekey":
			p.secret, err = key(v)
		case "[peer]publickey":
			p.public, err = key(v)
		case "[peer]presharedkey":
			p.psk, err = key(v)
		case "[peer]persistentkeepalive":
			p.keepalive, err = number(v, 0, 65535)
		case "[interface]listenport":
			p.listen, err = number(v, 0, 65535)
		case "[interface]mtu":
			p.mtu, err = number(v, 1280, 9000)
		case "[interface]address", "[peer]allowedips":
			for _, token := range strings.Split(v, ",") {
				s := strings.TrimSpace(token)
				prefix, e := netip.ParsePrefix(s)
				if e != nil && k == "address" {
					ip, e2 := netip.ParseAddr(s)
					if e2 == nil {
						prefix = netip.PrefixFrom(ip, ip.BitLen())
						e = nil
					}
				}
				if e != nil || prefix.Addr().Is4In6() {
					err = errors.New("invalid IP prefix")
					break
				}
				if k == "address" {
					p.addresses = append(p.addresses, prefix.String())
				} else {
					p.routes = append(p.routes, prefix.Masked().String())
				}
			}
		case "[interface]dns":
			for _, token := range strings.Split(v, ",") {
				a, e := netip.ParseAddr(strings.TrimSpace(token))
				if e != nil || a.Zone() != "" {
					err = errors.New("use DNS server IP addresses; search domains are unsupported")
					break
				}
				p.dns = append(p.dns, a.String())
			}
		case "[peer]endpoint":
			host, port, e := net.SplitHostPort(v)
			if e != nil {
				err = errors.New("use host:port or [IPv6]:port")
				break
			}
			if ip, e := netip.ParseAddr(host); e == nil && ip.Zone() == "" {
				p.host = ip.String()
			} else {
				p.host, err = domainName(host)
			}
			if err == nil {
				p.port, err = number(port, 1, 65535)
			}
		default:
			// Only echo short directive identifiers, never arbitrary profile text.
			label := "directive"
			if len(k) > 0 && len(k) <= 24 && strings.Trim(k, "abcdefghijklmnopqrstuvwxyz") == "" {
				label = k
			}
			return nil, fmt.Errorf("Line %d: unsupported %s in %s.", i+1, label, section)
		}
		if err != nil {
			return nil, fmt.Errorf("Line %d (%s): %s.", i+1, k, err)
		}
	}
	if p.secret == "" || p.public == "" || p.host == "" {
		return nil, errors.New("The profile needs PrivateKey, peer PublicKey and Endpoint.")
	}
	var set netipx.IPSetBuilder
	for _, s := range p.routes {
		set.AddPrefix(netip.MustParsePrefix(s))
	}
	routes, err := set.IPSet()
	if err != nil {
		return nil, errors.New("Invalid AllowedIPs.")
	}
	var v4, v6 bool
	for _, s := range p.addresses {
		if netip.MustParsePrefix(s).Addr().Is4() {
			v4 = true
		} else {
			v6 = true
		}
	}
	if !v4 || !routes.ContainsPrefix(netip.MustParsePrefix("0.0.0.0/0")) {
		return nil, errors.New("Full tunnel requires an IPv4 Address and AllowedIPs covering 0.0.0.0/0.")
	}
	p.ipv6 = v6 && routes.ContainsPrefix(netip.MustParsePrefix("::/0"))
	if len(p.dns) == 0 {
		p.dns = []string{"1.1.1.1"}
	}
	for _, s := range p.dns {
		if netip.MustParseAddr(s).Is6() && !p.ipv6 {
			return nil, errors.New("IPv6 DNS requires an IPv6 address and full ::/0 coverage.")
		}
	}
	return p, nil
}
