import SwiftUI

/**
 * Phase 2 — Swara iOS App Entry Point
 *
 * This file is the Xcode project entry point. The shared Kotlin business
 * logic is compiled to an XCFramework (SwaraShared.xcframework) and imported
 * here automatically by the Gradle KMM plugin.
 *
 * This file will evolve to:
 *   1. Initialize the KMP Koin DI container
 *   2. Pass a SwaraViewModel (bridged from KMP) to ComposeUIViewController
 *      when we migrate the UI to Compose Multiplatform
 */
@main
struct SwaraApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
