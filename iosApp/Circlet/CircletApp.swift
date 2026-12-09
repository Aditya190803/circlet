import CircletKit
import SwiftUI

@main
struct CircletApp: App {
    init() {
        // Runs on every launch, including background relaunches for Bluetooth state restoration.
        MainViewControllerKt.startCirclet()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
