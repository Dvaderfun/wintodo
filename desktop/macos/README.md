# Wintodo for macOS

Planned native Mac desktop client. This directory is its home; there is no Xcode project or downloadable app yet. Start with a macOS app target in Swift using [SwiftUI](https://developer.apple.com/swiftui/) and its `App`/scene lifecycle. Follow [Apple's macOS planning guide](https://developer.apple.com/macos/planning/) for windows, menus, keyboard commands and accessibility. Use AppKit for individual desktop behaviors SwiftUI doesn't cover; [`NSViewRepresentable`](https://developer.apple.com/documentation/swiftui/nsviewrepresentable) lets a native AppKit view participate in a SwiftUI hierarchy.

Keep the Mac window, settings, Keychain access and notifications here. When the [mobile KMP project](../../mobile/) has task and sync logic, evaluate a macOS target of the same library. Before adopting it, prove that Swift can observe task updates, cancel work and recover from a failed sync without blocking the UI. The [client compatibility contract](../../contracts/README.md) defines what travels through `VTODO` and CalDAV regardless of library choice.

**First milestone:** on a Mac, create a task offline with a keyboard command, relaunch and find it again. Sync a selected list with Windows through a real CalDAV server and check the same task UID on both devices. Record the macOS/Xcode versions used when the first build and test commands land here.

See the [client repository decision](../../docs/adr/ADR-028-client-repository-topology.md) for build and release boundaries.
Use [Apple's SwiftUI documentation](https://developer.apple.com/documentation/swiftui) and the [skills supplied by Xcode](https://developer.apple.com/documentation/xcode/extending-and-customizing-agents). Verify selection by stable task UID across refreshes. Once a target exists, build and test its declared scheme on a Mac.
