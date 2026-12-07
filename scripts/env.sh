# Sets up the build tools that live inside this project (toolchain/).
# Used by the other scripts: source scripts/env.sh
EMA_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
export JAVA_HOME="$(ls -d "$EMA_ROOT"/toolchain/jdk-17* | head -1)"
export ANDROID_HOME="$EMA_ROOT/toolchain/android-sdk"
export ANDROID_USER_HOME="$EMA_ROOT/toolchain/home/.android"
export GRADLE_USER_HOME="$EMA_ROOT/toolchain/gradle-home"
export PATH="$JAVA_HOME/bin:$PATH"
# Temporary files stay inside the project.
export TMPDIR="$EMA_ROOT/toolchain/tmp"; mkdir -p "$TMPDIR"
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$TMPDIR"

# If a web proxy is set (e.g. inside Claude Code's sandbox), pass it on to Java.
# Credentials are read from the environment at run time and never stored.
if [ -n "${HTTPS_PROXY:-}" ]; then
  _p="${HTTPS_PROXY#*://}"; _auth=""; _hp="$_p"
  case "$_p" in *@*) _auth="${_p%@*}"; _hp="${_p##*@}";; esac
  _hp="${_hp%/}"; _host="${_hp%:*}"; _port="${_hp##*:}"
  _opts="-Dhttps.proxyHost=$_host -Dhttps.proxyPort=$_port -Dhttp.proxyHost=$_host -Dhttp.proxyPort=$_port"
  _opts="$_opts -Dhttp.nonProxyHosts=localhost|127.0.0.1 -Djdk.http.auth.tunneling.disabledSchemes="
  if [ -n "$_auth" ]; then
    _u="${_auth%%:*}"; _pw="${_auth#*:}"
    _opts="$_opts -Dhttps.proxyUser=$_u -Dhttps.proxyPassword=$_pw -Dhttp.proxyUser=$_u -Dhttp.proxyPassword=$_pw"
  fi
  export JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS $_opts"
  unset _p _auth _hp _host _port _opts _u _pw
fi
