# ui.desktop

Optional desktop integration sibling package (`namespace ui.desktop`; `caps: []`) providing native file dialogs, dock badge updates, scheme-validated external URL opening, file-manager reveal, bundle-guarded user notifications (with dismissal), clipboard file-URL/PNG access, and the pure-Blood `CredentialHost` credential-storage service. Kept separate from `pkg/ui` so web, mobile, headless, and overlay callers do not pull in desktop frameworks.

## Key files

- `package.blood` — package manifest and per-OS FFI link rules
- `desktop.blood` — public desktop integration API
- `system.blood` — native `Host.Live` layer over `desktop_abi.h` (short-circuits to `Unsupported` on WebAssembly)
- `memory.blood` — deterministic in-memory `Host.Memory` test double and `MemoryDesktopCtrl`
- `cred.blood` — pure-Blood `CredentialHost` service and deterministic in-memory `CredentialHost.Memory` / `MemoryCredentialCtrl` test double
- `cred_abi.h`, `cred_live.blood` — shared native credential C ABI and `CredentialHost.Live` layer over `CredentialSys` (Darwin Keychain and Windows Credential Manager; fails `CredentialError.Unsupported` on other targets)
- `darwin/` — Darwin Keychain shim (`keychain_darwin.m`; linked on macOS with `Foundation` and `Security`)
- `desktop_abi.h`, `desktop_url.h`, `desktop_stub.c` — C ABI header, shared internal URL syntax validator, and `Unsupported` stub linked on Linux
- `mac/` — macOS implementation (`desktop_mac.m`) and native test files (`desktop_mac_test_hooks.h`, `desktop_mac_tests.m`)
- `win/` — Windows C23 Win32/COM implementation (`desktop_win.c`, where dock badges and notifications return `Unsupported`, and `cred_win.c` for Credential Manager via `advapi32`, 2,560-byte secret cap; `CRED_PERSIST_LOCAL_MACHINE` stores entries per current Windows user on the local machine, not roamed and readable by any process of that user, so pick an application-specific `service_name`)
- `desktop_tests.blood`, `cred_tests.blood`, `cred_live_tests.blood` — unit tests

## Check & test

```sh
blood check pkg/ui/desktop/
blood test pkg/ui/desktop/
```

The default suite does not touch a live credential vault (so it also passes in Windows logon sessions without a credential store). The live Windows Credential Manager round-trip is a separate standalone target in [`tools/verify/windows-cred/`](../../../tools/verify/windows-cred/) (outside `workspace.blood`); stage it into a disposable workspace and run it under an isolated account with a credential store:

```powershell
$ws = Join-Path $env:TEMP "windows-cred-ws-$PID"
New-Item -ItemType Directory -Force -Path "$ws/pkg/ui", "$ws/tools/verify" | Out-Null
Copy-Item -Recurse std "$ws/std"
Copy-Item -Recurse pkg/ui/desktop "$ws/pkg/ui/desktop"
Copy-Item -Recurse tools/verify/windows-cred "$ws/tools/verify/windows-cred"
Set-Content -Path "$ws/workspace.blood" -Value 'Workspace { members: ["std", "pkg/ui/desktop", "tools/verify/windows-cred"] }'
Push-Location $ws
try {
  $env:BLOOD_STD_STORE = "0"
  blood build --dev windows_cred.main -o "$ws/windows-cred.exe"
  & "$ws/windows-cred.exe"
} finally {
  Pop-Location
  Remove-Item -LiteralPath $ws -Recurse -Force
}
```
