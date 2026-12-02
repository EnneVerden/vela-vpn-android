# Source from bash. Keep project-local caches and inherit the managed proxy and CA.
vela_root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
export JAVA_HOME="$vela_root/.cloud/jdk"
export ANDROID_HOME="$vela_root/.cloud/android" ANDROID_SDK_ROOT="$vela_root/.cloud/android"
export ANDROID_USER_HOME="$vela_root/.cloud/android-user"
export GRADLE_USER_HOME="$vela_root/.cloud/gradle"
export GOPATH="$vela_root/.cloud/gopath" GOCACHE="$vela_root/.cloud/go-cache" GOTOOLCHAIN=local
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/12.0/bin:$ANDROID_HOME/platform-tools:$vela_root/.cloud/go/bin:$PATH"
# sdkmanager, Gradle and the Wrapper are Java clients and need JVM proxy properties.
vela_java_network=$(python3 - <<'PY'
import os
from urllib.parse import urlsplit
for protocol in ("http", "https"):
    address = os.getenv(protocol + "_proxy") or os.getenv(protocol.upper() + "_PROXY")
    if address:
        p = urlsplit(address)
        print(f"-D{protocol}.proxyHost={p.hostname} -D{protocol}.proxyPort={p.port or 80}", end=" ")
PY
)
if [[ -f /etc/ssl/certs/java/cacerts ]]; then
    vela_java_network+=" -Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts"
fi
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} $vela_java_network -Duser.home=$vela_root/.cloud/user"
mkdir -p "$vela_root/.cloud/user"
unset vela_java_network vela_root
