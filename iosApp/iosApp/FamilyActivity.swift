import Foundation
import ActivityKit
import WidgetKit

enum FamilyActivity {
    static var pending: Task<Void, Never>?

    static func publish(_ json: String) {
        FamilyStorage.defaults?.set(UserDefaults.standard.string(forKey: "language"), forKey: "language")
        let data = Data(json.utf8)
        let rows = (try? JSONDecoder().decode([ChildSnapshot].self, from: data)) ?? []
        if rows.isEmpty { FamilyStorage.defaults?.removeObject(forKey: "state") }
        else { FamilyStorage.defaults?.set(data, forKey: "state") }
        WidgetCenter.shared.reloadTimelines(ofKind: "FamilySleep")
        let prior = pending
        pending = Task { @MainActor in
            await prior?.value
            let expiry = rows.compactMap(\.forecastUntil).min().map { Date(timeIntervalSince1970: TimeInterval($0)) }
            let content = ActivityContent(state: FamilyAttributes.ContentState(children: rows), staleDate: expiry)
            let activities = Activity<FamilyAttributes>.activities
            if rows.isEmpty {
                for activity in activities { await activity.end(content, dismissalPolicy: .immediate) }
            } else if let activity = activities.first {
                await activity.update(content)
            } else if ActivityAuthorizationInfo().areActivitiesEnabled {
                _ = try? Activity.request(attributes: FamilyAttributes(), content: content, pushType: nil)
            }
        }
    }
}
