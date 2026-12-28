# Phone Control and View

## Build
1. Create a GitHub repo and upload the CONTENTS of this folder (include .github).
2. Actions > Build APK > Run workflow.
3. Download the PhoneControlAndView-debug artifact, unzip, install on both phones.

## Permissions (host phone)
- Screen capture: accept the system prompt each session (choose "Entire screen" if asked).
- Notifications: allow, so the STOP button is visible.
- Control Mode only: Settings > Accessibility > Phone Control and View > On.
  If greyed out on Android 13+: App info > menu > Allow restricted settings. Turn it off when not in use.

## Use
Same Wi-Fi. Host picks a mode and shares the 6-digit code. Guest enters it.
Host compares the Security ID on both phones, then taps Allow.

## Version 2
WebRTC video (encrypted; set up over the TLS link after host approval), adaptive resolution/FPS, live multi-finger control,
floating window (needs "Display over other apps" on the guest) plus PiP, ping/FPS/resolution, foreground services.
Uninstall version 1 first on both phones (CI debug signing keys differ between builds).

## Limitations
Untested: not compiled or run yet. Same Wi-Fi only. No audio. Secure screens appear black.
Touch is replayed in 20 ms segments through Accessibility, so fast games may still lag; host-side touches can cancel it.
Battery savers can still close the app.
