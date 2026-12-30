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
    static var language: String {
        #if WIDGET_EXTENSION
        let preference = defaults?.string(forKey: "language")
        #else
        let preference = UserDefaults.standard.string(forKey: "language")
        #endif
        let tag = preference ?? Locale.preferredLanguages.first ?? "en-US"
        let code = Locale(identifier: tag).language.languageCode?.identifier ?? "en"
        if code == "zh" { return "zh-Hans" }
        return ["hi", "es", "ar", "ru"].contains(code) ? code : "en"
    }

    static func text(_ key: String) -> String {
        guard let path = Bundle.main.path(forResource: language, ofType: "lproj"),
              let bundle = Bundle(path: path) else { return key }
        return bundle.localizedString(forKey: key, value: key, table: nil)
    }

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
    static var title: LocalizedStringResource = "Change sleep status"
    static var openAppWhenRun = false
    static var isDiscoverable = false
    @Parameter(title: "Child") var child: String
    @Parameter(title: "Status") var token: String
    @Parameter(title: "Action") var operation: String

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
