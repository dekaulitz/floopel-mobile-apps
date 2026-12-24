import SwiftUI
import UIKit
import TravelerKit

private struct TravelerComposeView: UIViewControllerRepresentable {
    func makeCoordinator() -> TravelerPlatformBridge {
        TravelerPlatformBridge(bundle: .main)
    }

    func makeUIViewController(context: Context) -> UIViewController {
        let platform = context.coordinator
        let controller = MainViewControllerKt.MainViewController(
            apiOrigin: platform.apiOrigin,
            appVersion: platform.appVersion,
            publicWebOrigin: platform.publicWebOrigin,
            language: platform.language,
            platform: platform
        )
        platform.presenter = controller
        return controller
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}

    static func dismantleUIViewController(_ uiViewController: UIViewController, coordinator: TravelerPlatformBridge) {
        coordinator.presenter = nil
    }
}

struct ContentView: View {
    var body: some View {
        TravelerComposeView()
            .ignoresSafeArea()
    }
}
