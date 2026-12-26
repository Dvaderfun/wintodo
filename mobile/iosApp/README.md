# iOS app

The iOS app owns its SwiftUI views, navigation, VoiceOver experience and
notification permissions. Keep account credentials in Keychain. Call the
[shared Kotlin module](../shared/README.md) for task operations and sync;
the app requests work on foreground activation and handles any background
opportunities that iOS grants.

The app targets iOS 17 and later. On an Apple Silicon Mac with Xcode 26.4
and JDK 21, open `iosApp/Wintodo.xcodeproj`, select the shared `Wintodo`
scheme and an iOS simulator, and run. The build phase invokes the Gradle
wrapper and links the local `WintodoShared` static framework. No signing team
is needed for a simulator build. For a physical device, set your Apple team
locally.

From `mobile/`:

```bash
./gradlew :shared:iosSimulatorArm64Test
xcodebuild -project iosApp/Wintodo.xcodeproj -scheme Wintodo \
  -configuration Debug -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath build/ios CODE_SIGNING_ALLOWED=NO build
```

The task editor expands from the floating add button, uses native input and date pickers, and respects Reduce Motion. The asset catalog contains template Material Symbols Rounded for app commands and Wintodo’s Glide for the launcher. Navigation, menus and system pickers stay native.

Use the same [organizer smoke test as Android](../androidApp/README.md) with
the native navigation stack, Settings form and date picker. The app supplies
an Application Support path to the shared repository and reloads the local
day on activation or a date/time-zone change. Compiling the two Apple KLIBs
on Windows does not verify Swift compilation, framework linkage or VoiceOver.

Once CalDAV is implemented, run the [Windows handoff
check](../README.md): create a task in a synced
list while offline and terminate the app. Reopen it with connectivity and
verify that it resumes the pending edit without needing a background wake.

Bind selection by task UID. Cancelling an observation when its view disappears
must not discard an edit already committed to the local queue. Use
[Apple's SwiftUI documentation](https://developer.apple.com/documentation/swiftui)
and, inside Xcode, its [built-in agent skills](https://developer.apple.com/documentation/xcode/extending-and-customizing-agents).
