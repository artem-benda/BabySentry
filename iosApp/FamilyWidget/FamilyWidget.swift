import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit

private struct FamilyEntry: TimelineEntry {
    let date: Date
    let rows: [ChildSnapshot]
}

private struct FamilyProvider: TimelineProvider {
    func placeholder(in context: Context) -> FamilyEntry { FamilyEntry(date: Date(), rows: []) }
    func getSnapshot(in context: Context, completion: @escaping (FamilyEntry) -> Void) {
        completion(FamilyEntry(date: Date(), rows: FamilyStorage.rows))
    }
    func getTimeline(in context: Context, completion: @escaping (Timeline<FamilyEntry>) -> Void) {
        let rows = FamilyStorage.rows
        let now = Date()
        let changes = Set(rows.compactMap(\.forecastUntil))
            .map { Date(timeIntervalSince1970: TimeInterval($0)) }
            .filter { $0 > now }.sorted()
        let entries = ([now] + changes).map { FamilyEntry(date: $0, rows: rows) }
        completion(Timeline(entries: entries, policy: .atEnd))
    }
}

private struct SleepRows: View {
    let rows: [ChildSnapshot]
    var date = Date()
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if rows.isEmpty { Text(FamilyStorage.text("BabySentry · Enable widgets in Settings")) }
            ForEach(rows) { row in
                HStack(spacing: 5) {
                    VStack(alignment: .leading, spacing: 1) {
                        HStack(spacing: 4) {
                            Text(row.name).bold()
                            Text(row.state)
                            if let start = row.since {
                                Text(Date(timeIntervalSince1970: TimeInterval(start)), style: .timer)
                                    .monospacedDigit().frame(maxWidth: 75)
                            }
                        }
                        if let end = row.forecastUntil, TimeInterval(end) > date.timeIntervalSince1970 {
                            Text(row.forecast).foregroundStyle(.secondary)
                        }
                    }
                    Spacer(minLength: 0)
                    if row.action == "choose" {
                        Button(FamilyStorage.text("Day"), intent: ChangeSleepIntent(row, "day"))
                        Button(FamilyStorage.text("Night"), intent: ChangeSleepIntent(row, "night"))
                    } else {
                        Button(row.action == "wake" ? FamilyStorage.text("Woke up") : row.action == "resume" ? FamilyStorage.text("Back asleep") : FamilyStorage.text("Asleep"),
                               intent: ChangeSleepIntent(row, row.action))
                    }
                }
                .buttonStyle(.borderedProminent).controlSize(.small).tint(.teal)
            }
        }
        .font(.caption).lineLimit(1).minimumScaleFactor(0.7)
        .environment(\.layoutDirection, FamilyStorage.language == "ar" ? .rightToLeft : .leftToRight)
    }
}

private struct SleepWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "FamilySleep", provider: FamilyProvider()) { entry in
            SleepRows(rows: entry.rows, date: entry.date).containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName(Text(FamilyStorage.text("Baby routines")))
        .description(Text(FamilyStorage.text("Sleep timers, predictions and controls")))
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

private struct SleepLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: FamilyAttributes.self) { context in
            SleepRows(rows: context.state.children).padding(10)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.bottom) {
                    SleepRows(rows: context.state.children)
                }
            } compactLeading: {
                Image(systemName: "moon.fill")
            } compactTrailing: {
                if let start = context.state.children.first?.since {
                    Text(Date(timeIntervalSince1970: TimeInterval(start)), style: .timer)
                        .monospacedDigit().frame(maxWidth: 64)
                } else { Text(FamilyStorage.text("Sleep")) }
            } minimal: {
                Image(systemName: "moon.fill")
            }
        }
    }
}

@main
struct BabySentryWidgets: WidgetBundle {
    var body: some Widget { SleepWidget(); SleepLiveActivity() }
}
