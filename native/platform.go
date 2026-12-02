package main

// Android owns addressing, application exclusions, and network-change notifications.
// Optional capability methods follow sing-box's Linux platform adapter (GPL-3.0+).
import (
	"context"
	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing-tun"
	"github.com/sagernet/sing/common/logger"
	"golang.org/x/sys/unix"
	"net/netip"
	"os"
)

type phonePlatform struct{ tunFD int }

func (*phonePlatform) Initialize(adapter.NetworkManager) error     { return nil }
func (*phonePlatform) UsePlatformAutoDetectInterfaceControl() bool { return false }
func (*phonePlatform) AutoDetectInterfaceControl(int) error        { return os.ErrInvalid }
func (*phonePlatform) UsePlatformInterface() bool                  { return true }
func (p *phonePlatform) OpenInterface(options *tun.Options, _ option.TunPlatformOptions) (tun.Tun, error) {
	fd, err := unix.Dup(p.tunFD)
	if err != nil {
		return nil, err
	}
	unix.CloseOnExec(fd)
	options.FileDescriptor = fd
	options.EXP_ExternalConfiguration = true
	return tun.New(*options)
}
func (*phonePlatform) ProcessPlatformOptions(option.TunPlatformOptions) error { return nil }
func (*phonePlatform) UsePlatformDefaultInterfaceMonitor() bool               { return true }
func (*phonePlatform) CreateDefaultInterfaceMonitor(logger.Logger) tun.DefaultInterfaceMonitor {
	return nil
}
func (p *phonePlatform) UsePlatformNetworkInterfaces() bool {
	return false
}

func (p *phonePlatform) NetworkInterfaces() ([]adapter.NetworkInterface, error) {
	return nil, os.ErrInvalid
}

func (p *phonePlatform) UnderNetworkExtension() bool {
	return false
}

func (p *phonePlatform) NetworkExtensionIncludeAllNetworks() bool {
	return false
}

func (p *phonePlatform) ClearDNSCache() {
}

func (p *phonePlatform) RequestPermissionForWIFIState() error {
	return nil
}

func (p *phonePlatform) ReadWIFIState(ctx context.Context) adapter.WIFIState {
	return adapter.WIFIState{}
}

func (p *phonePlatform) UsePlatformConnectionOwnerFinder() bool {
	return false
}

func (p *phonePlatform) FindConnectionOwner(request *adapter.FindConnectionOwnerRequest) (*adapter.ConnectionOwner, error) {
	return nil, os.ErrInvalid
}

func (p *phonePlatform) UsePlatformWIFIMonitor() bool {
	return false
}

func (p *phonePlatform) UsePlatformNotification() bool {
	return false
}

func (p *phonePlatform) SendNotification(notification *adapter.Notification) error {
	return os.ErrInvalid
}

func (p *phonePlatform) CancelNotification(identifier string, typeID int32) error {
	return os.ErrInvalid
}

func (p *phonePlatform) MyInterfaceAddress() []netip.Addr {
	return nil
}

func (p *phonePlatform) UsePlatformNeighborResolver() bool {
	return false
}

func (p *phonePlatform) StartNeighborMonitor(listener adapter.NeighborUpdateListener) error {
	return os.ErrInvalid
}

func (p *phonePlatform) CloseNeighborMonitor(listener adapter.NeighborUpdateListener) error {
	return nil
}

func (p *phonePlatform) UsePlatformShell() bool {
	return false
}

func (p *phonePlatform) CheckPlatformShell() error {
	return nil
}

func (p *phonePlatform) OpenShellSession(user *adapter.PlatformUser, command string, environ []string, term string, rows int32, cols int32) (adapter.ShellSession, error) {
	return nil, os.ErrInvalid
}

func (p *phonePlatform) LookupUser(username string) (*adapter.PlatformUser, error) {
	return nil, os.ErrInvalid
}

func (p *phonePlatform) LookupSFTPServer() (string, error) {
	return "", os.ErrInvalid
}

func (p *phonePlatform) ReadSystemSSHHostKey() ([]byte, error) {
	return nil, os.ErrInvalid
}

func (p *phonePlatform) TailscaleHostname() string {
	return ""
}

func (p *phonePlatform) UsePlatformBridge() bool {
	return false
}

func (p *phonePlatform) CreateBridge(options adapter.BridgeOptions) (adapter.BridgeSession, error) {
	return nil, os.ErrInvalid
}
