import Foundation
import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit
#if !WIDGET_EXTENSION
import Shared
#endif

struct ChildSnapshot: Codable, Hashable, Identifiable {
    let id: String
    let name: String
    let state: String
    let since: Int64?
    let forecast: String
    let forecastUntil: Int64?
    let token: String
    let action: String
}

struct FamilyAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var children: [ChildSnapshot]
    }
}

enum FamilyStorage {
    static var defaults: UserDefaults? {
        guard let group = Bundle.main.object(forInfoDictionaryKey: "WidgetGroup") as? String else { return nil }
        return UserDefaults(suiteName: group)
    }

    static var rows: [ChildSnapshot] {
        guard let data = defaults?.data(forKey: "state") else { return [] }
        return (try? JSONDecoder().decode([ChildSnapshot].self, from: data)) ?? []
    }
}

// LiveActivityIntent executes in the app process, where the private database lives.
struct ChangeSleepIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Изменить состояние сна"
    static var openAppWhenRun = false
    static var isDiscoverable = false
    @Parameter(title: "Ребёнок") var child: String
    @Parameter(title: "Состояние") var token: String
    @Parameter(title: "Действие") var operation: String

    init() {}
    init(_ row: ChildSnapshot, _ action: String) {
        child = row.id
        token = row.token
        operation = action
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        #if !WIDGET_EXTENSION
        let folder = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                                 appropriateFor: nil, create: false)
        let path = folder.appendingPathComponent("family.db").path
        guard BedtimeNotifications.shared.bridge.quickAction(path: path, child: child, token: token, operation: operation) else {
            throw CocoaError(.fileWriteUnknown)
        }
        await FamilyActivity.pending?.value
        #endif
        return .result()
    }
}
