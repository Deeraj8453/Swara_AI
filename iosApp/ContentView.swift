import SwiftUI
import shared

/**
 * ContentView.swift
 *
 * Hosts the shared Compose Multiplatform ChatScreen via ComposeUIViewController.
 * The shared KMP module exposes MainViewController(presenter:) from iosMain.
 */
struct ContentView: UIViewControllerRepresentable {

    func makeUIViewController(context: Context) -> UIViewController {
        // Initialize KMP/Koin and get the presenter from the shared DI graph.
        // TODO: wire Koin iOS module to provide ChatPresenter.
        // For now, a placeholder ChatPresenter is used.
        //
        // Replace with:
        //   return MainViewControllerKt.MainViewController(presenter: KoinIosModule.chatPresenter)
        return UIViewController() // placeholder until Koin iOS is wired
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentViewWrapper: View {
    var body: some View {
        ContentView()
            .ignoresSafeArea()
    }
}
