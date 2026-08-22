import SwiftUI
// Phase 2: Once Compose Multiplatform is integrated, this view will be replaced
// with ComposeView wrapping the shared ChatScreen composable.

/**
 * iOS main ContentView
 *
 * Currently a placeholder. The plan is:
 *  1. Import the SwaraShared XCFramework
 *  2. Initialize PersonaEngine, AgentOrchestrator via Koin from the shared module
 *  3. Display the shared ChatScreen via ComposeUIViewController
 */
struct ContentView: View {
    @State private var message = ""
    @State private var response = "Hi! I am Swara AI. Tap Send to talk to me."

    var body: some View {
        ZStack {
            // Background gradient
            LinearGradient(
                colors: [Color(red: 0.05, green: 0.05, blue: 0.12), Color(red: 0.1, green: 0.05, blue: 0.2)],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            VStack(spacing: 0) {
                // Top bar
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Swara AI")
                            .font(.title2.bold())
                            .foregroundColor(.white)
                        Text("iOS • KMP Bridge Active")
                            .font(.caption)
                            .foregroundColor(Color(red: 1.0, green: 0.65, blue: 0.0))
                    }
                    Spacer()
                }
                .padding()
                .background(.ultraThinMaterial)

                Spacer()

                // Response bubble
                HStack {
                    Text(response)
                        .padding()
                        .background(.ultraThinMaterial)
                        .cornerRadius(16)
                        .foregroundColor(.white)
                    Spacer()
                }
                .padding()

                Spacer()

                // Input bar
                HStack(spacing: 12) {
                    TextField("Message Swara…", text: $message)
                        .textFieldStyle(.plain)
                        .padding(12)
                        .background(Color.white.opacity(0.1))
                        .cornerRadius(20)
                        .foregroundColor(.white)
                        .tint(Color(red: 1.0, green: 0.65, blue: 0.0))

                    Button(action: sendMessage) {
                        Image(systemName: "arrow.up.circle.fill")
                            .font(.system(size: 36))
                            .foregroundColor(Color(red: 1.0, green: 0.65, blue: 0.0))
                    }
                    .disabled(message.isEmpty)
                }
                .padding()
                .background(.ultraThinMaterial)
            }
        }
    }

    func sendMessage() {
        // TODO: Bridge to KMP AgentOrchestrator via shared framework
        response = "iOS ↔ KMP bridge is being set up. Your message: '\(message)'"
        message = ""
    }
}
