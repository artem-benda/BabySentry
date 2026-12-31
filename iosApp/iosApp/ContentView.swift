import UIKit
import SwiftUI
import Shared
import UserNotifications

final class BedtimeNotifications: NSObject, UNUserNotificationCenterDelegate {
    static let shared = BedtimeNotifications()
    private let center = UNUserNotificationCenter.current()
    lazy var bridge: IosAlerts = IosAlerts(ask: { [weak self] openSettings in
        self?.center.getNotificationSettings { settings in
            if settings.authorizationStatus == .notDetermined {
                UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
            } else if openSettings.boolValue {
                DispatchQueue.main.async {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
            }
        }
    }, checkPermission: { [weak self] in
        self?.center.getNotificationSettings { settings in
            let status: String
            switch settings.authorizationStatus {
            case .denied: status = FamilyStorage.text("Notifications blocked")
            case .notDetermined: status = FamilyStorage.text("Permission not requested yet")
            case .provisional: status = FamilyStorage.text("Quiet notifications allowed")
            default: status = FamilyStorage.text("Notifications allowed")
            }
            DispatchQueue.main.async { self?.bridge.permissionStatus(message: status) }
        }
    }, sendTest: { [weak self] in
        let content = UNMutableNotificationContent()
        content.title = "BabySentry"
        content.body = FamilyStorage.text("Test notification")
        content.sound = .default
        self?.center.add(UNNotificationRequest(identifier: "test", content: content, trigger: nil))
    }, update: { [weak self] reminders in
        self?.replace(reminders)
    }, choose: {
        JournalFiles.shared.pick()
    }, chooseBackup: {
        JournalFiles.shared.chooseBackup()
    }, saveBackup: { path in
        JournalFiles.shared.saveBackup(path)
    }, saveFile: { name, base64 in
        JournalFiles.shared.save(name, base64)
    }, snapshot: { json in
        FamilyActivity.publish(json)
    })

    override init() {
        super.init()
        center.delegate = self
    }

    private func configureCategories() {
        let sleep = UNNotificationAction(identifier: "sleep", title: FamilyStorage.text("Asleep"), options: .foreground)
        let snooze = UNNotificationAction(identifier: "snooze", title: FamilyStorage.text("In 10 minutes"), options: .foreground)
        center.setNotificationCategories([UNNotificationCategory(identifier: "bedtime",
            actions: [sleep, snooze], intentIdentifiers: [], options: [])])
    }

    private func replace(_ reminders: [Reminder]) {
        configureCategories()
        center.removeAllPendingNotificationRequests()
        center.removeAllDeliveredNotifications()
        for reminder in reminders {
            let content = UNMutableNotificationContent()
            content.title = reminder.feeding ? FamilyStorage.text("Feeding reminder") : FamilyStorage.text("Time to get ready for bed")
            content.body = reminder.names
            content.sound = .default
            content.categoryIdentifier = reminder.feeding ? "feeding" : "bedtime"
            content.userInfo = ["ids": reminder.ids]
            let delay = TimeInterval(reminder.at) - Date().timeIntervalSince1970
            guard delay > 0 else { continue }
            let trigger = UNTimeIntervalNotificationTrigger(timeInterval: delay, repeats: false)
            center.add(UNNotificationRequest(identifier: content.categoryIdentifier + "-" + reminder.ids.joined(separator: "-"), content: content, trigger: trigger))
        }
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
        withCompletionHandler completion: @escaping (UNNotificationPresentationOptions) -> Void) {
        completion([.banner, .sound])
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
        withCompletionHandler completion: @escaping () -> Void) {
        let feeding = response.notification.request.content.categoryIdentifier == "feeding"
        let ids = response.notification.request.content.userInfo["ids"] as? [String] ?? []
        DispatchQueue.main.async {
            self.bridge.respond(ids: ids, snooze: response.actionIdentifier == "snooze", feeding: feeding)
            completion()
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeCoordinator() -> MotionPreference { MotionPreference() }

    func makeUIViewController(context: Context) -> UIViewController {
        context.coordinator.reduced = reduceMotion
        let directory = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            var local = directory
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try local.setResourceValues(values)
            return MainViewControllerKt.MainViewController(path: directory.appendingPathComponent("family.db").path,
                alerts: BedtimeNotifications.shared.bridge, motion: context.coordinator)
        } catch {
            let controller = UIViewController()
            let label = UILabel()
            label.text = FamilyStorage.text("Could not open storage")
            label.textAlignment = .center
            controller.view = label
            return controller
        }
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
        context.coordinator.reduced = reduceMotion
    }
}

struct ContentView: View {
    var body: some View {
        ComposeView().ignoresSafeArea().onOpenURL { url in
            JournalFiles.shared.readBackup(url)
        }
    }
}
