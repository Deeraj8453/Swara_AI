// swift-tools-version: 5.9
// Swara iOS Package manifest
// This is used to declare the Swift Package dependencies for the iosApp.
// The actual XCFramework (SwaraShared.xcframework) will be added via the Gradle KMM plugin.

import PackageDescription

let package = Package(
    name: "SwaraAI",
    platforms: [
        .iOS(.v16) // Minimum iOS 16 for SwiftUI features used
    ],
    products: [
        .library(name: "SwaraAI", targets: ["SwaraAI"])
    ],
    targets: [
        .target(
            name: "SwaraAI",
            path: "Sources"
        )
    ]
)
