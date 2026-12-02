package main

import (
	"context"

	box "github.com/sagernet/sing-box"
	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/certificate"
	"github.com/sagernet/sing-box/adapter/endpoint"
	"github.com/sagernet/sing-box/adapter/inbound"
	"github.com/sagernet/sing-box/adapter/outbound"
	boxservice "github.com/sagernet/sing-box/adapter/service"
	"github.com/sagernet/sing-box/dns"
	"github.com/sagernet/sing-box/dns/transport"
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing-box/protocol/direct"
	tunprotocol "github.com/sagernet/sing-box/protocol/tun"
	"github.com/sagernet/sing-box/protocol/wireguard"
	"github.com/sagernet/sing/common/json"
	"github.com/sagernet/sing/service"
)

func engineContext(p adapter.PlatformInterface) context.Context {
	ins := inbound.NewRegistry()
	tunprotocol.RegisterInbound(ins)
	outs := outbound.NewRegistry()
	direct.RegisterOutbound(outs)
	ends := endpoint.NewRegistry()
	wireguard.RegisterEndpoint(ends)
	resolvers := dns.NewTransportRegistry()
	transport.RegisterUDP(resolvers)
	ctx := box.Context(context.Background(), ins, outs, ends, resolvers, boxservice.NewRegistry(), certificate.NewRegistry())
	return service.ContextWith[adapter.PlatformInterface](ctx, p)
}

func openEngine(ctx context.Context, config []byte) (*box.Box, error) {
	options, err := json.UnmarshalExtendedContext[option.Options](ctx, config)
	if err != nil {
		return nil, err
	}
	instance, err := box.New(box.Options{Context: ctx, Options: options})
	if err != nil {
		return nil, err
	}
	if err = instance.Start(); err != nil {
		return nil, err
	}
	return instance, nil
}
func main() {}
