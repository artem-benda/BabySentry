import SwiftUI

@main
struct iOSApp: App {
    init() { _ = BedtimeNotifications.shared }
    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
