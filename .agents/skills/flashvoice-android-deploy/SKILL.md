---
name: flashvoice-android-deploy
description: >-
  Use this skill when building FlashVoice Android APKs, rebuilding librime JNI
  .so libraries, installing onto a Xiaomi/HyperOS device over wireless mDNS ADB
  from Windows PowerShell, checking live IME logcat diagnostics (e.g. FlashVoiceCand),
  regenerating Android launcher icons without Python/Pillow, or preparing a clean
  git commit in this repository.
---

# FlashVoice Android Build, Wireless ADB Deploy & Verification

## 1. JNI SO Rebuild (Only When `native-core/android/jni/rime_jni.cc` Changes)

Run via Git Bash (`C:\Program Files\Git\bin\bash.exe`) and verify `vendor/` stays clean:

```powershell
& "C:\Program Files\Git\bin\bash.exe" -lc "cd /d/Workspace/CodeLab/flashvoice-android && ABIS='arm64-v8a armeabi-v7a' bash scripts/build-rime-android.sh"
git -C vendor/librime status --short
```

## 2. TypeScript & Release APK Build (Windows PowerShell)

Always double-quote `-PreactNativeArchitectures=...` so PowerShell does not split on `,`:

```powershell
npx tsc --noEmit
cd android
.\gradlew assembleRelease "-PreactNativeArchitectures=arm64-v8a,armeabi-v7a"
```

Verify: both commands exit `0` and `android/app/build/outputs/apk/release/app-release.apk` updates.

## 3. Wireless mDNS ADB Discovery & Install (Space-Safe Serial)

Each tool call runs in a fresh PowerShell session. Always start the daemon, wait 3s, extract the full serial via regex (mDNS serials often contain spaces like `(2)`), and quote `"$serial"`:

```powershell
adb start-server
Start-Sleep -Seconds 3
$line = (adb devices -l | Select-String '\s+device\s+' | Select-Object -First 1).Line
if (-not $line -or $line -notmatch '^(.*?)\s+device\s+') { throw "No online ADB device found" }
$serial = $Matches[1].Trim()
Write-Host "Target device: [$serial]"
adb -s "$serial" install -r "D:\Workspace\CodeLab\flashvoice-android\android\app\build\outputs\apk\release\app-release.apk"
```

- Xiaomi/HyperOS requires **USB 安装** enabled in Developer Options (otherwise `INSTALL_FAILED_USER_RESTRICTED`).

## 4. Live IME Logcat Verification

Never assign to PowerShell's read-only `$pid` variable — use `$appPid`:

```powershell
adb start-server
Start-Sleep -Seconds 3
$line = (adb devices -l | Select-String '\s+device\s+' | Select-Object -First 1).Line
if ($line -match '^(.*?)\s+device\s+') { $serial = $Matches[1].Trim() }
$appPid = (adb -s "$serial" shell pidof com.flashvoice).Trim()
adb -s "$serial" logcat -d -s FlashVoiceCand FlashVoiceIme AndroidRuntime:E
```

## 5. Windows Shell & Git Hygiene Gotchas

- **No `rg`/`python` in PATH**: use PowerShell `Select-String` for search, and pipe inline Node scripts via single-quoted here-string (`@' ... '@ | node`) so PowerShell does not strip double quotes.
- **Smooth round launcher icons without Pillow**: use `.NET System.Drawing` (`Add-Type -AssemblyName System.Drawing`) with `TextureBrush` + `Graphics.FillEllipse` (`SmoothingMode.AntiAlias`) instead of `SetClip(GraphicsPath)` (which aliases).
- **Pre-commit checks**: verify `git -C vendor/rime-ice status --short` and `git -C vendor/librime status --short` are empty; exclude local screenshot folders (e.g., `test/`) when staging; if a stale 0-byte `.git/index.lock` blocks git, confirm `Get-Process git*` is empty before deleting it.
