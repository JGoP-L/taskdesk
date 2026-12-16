import SwiftUI

/// Repeat a task on a schedule without writing a cron (port of web/repeat.ts and web/Repeat.tsx).
enum RepeatKind: String, CaseIterable, Identifiable {
    case off, day, weekday, week, month, cron
    var id: String { rawValue }

    var labelKey: String {
        switch self {
        case .off: return "Off"
        case .day: return "Every day"
        case .weekday: return "Every weekday"
        case .week: return "Every week"
        case .month: return "Every month"
        case .cron: return "Custom (cron)"
        }
    }
}

struct RepeatSchedule: Equatable {
    var kind: RepeatKind = .off
    var hour: Int = 9
    var minute: Int = 0
    /// 0 = Sunday ... 6 = Saturday
    var weekday: Int = 1
    /// 1...28
    var date: Int = 1
    var cron: String = "0 9 * * 1-5"

    static let weekdays = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"] // i18n-ignore: tr() at render
    static let weekdayOrder = [1, 2, 3, 4, 5, 6, 0]

    var timeString: String {
        String(format: "%d:%02d", hour, minute)
    }

    var timeDate: Date {
        get {
            Calendar.current.date(bySettingHour: hour, minute: minute, second: 0, of: Date()) ?? Date()
        }
        set {
            let comps = Calendar.current.dateComponents([.hour, .minute], from: newValue)
            hour = min(23, max(0, comps.hour ?? 9))
            minute = min(59, max(0, comps.minute ?? 0))
        }
    }

    /// The cron expression for this choice, or nil when off or invalid.
    func toCron() -> String? {
        switch kind {
        case .off: return nil
        case .cron:
            let cleaned = cron.split(whereSeparator: \.isWhitespace).joined(separator: " ")
            return cleaned.isEmpty ? nil : cleaned
        case .day: return "\(minute) \(hour) * * *"
        case .weekday: return "\(minute) \(hour) * * 1-5"
        case .week: return "\(minute) \(hour) * * \(min(6, max(0, weekday)))"
        case .month: return "\(minute) \(hour) \(min(28, max(1, date))) * *"
        }
    }

    /// Client-side cron validation matching web/repeat.ts `cronProblem`.
    static func cronProblem(_ raw: String) -> String? {
        let f = raw.split(whereSeparator: \.isWhitespace).map(String.init)
        if f.count != 5 { return "Use 5 fields: minute hour day-of-month month day-of-week." }
        let allowed = CharacterSet(charactersIn: "0123456789*,/-")
        if !f.allSatisfy({ !$0.isEmpty && $0.unicodeScalars.allSatisfy(allowed.contains) }) {
            return "Use only numbers, *, commas, - and /."
        }
        guard let m = Int(f[0]), f[0].allSatisfy(\.isNumber), m >= 0, m <= 59 else {
            return "Give one minute (0-59): a chat repeats at most once an hour."
        }
        if f[2].allSatisfy(\.isNumber) && f[3].allSatisfy(\.isNumber) && f[4] == "*" {
            return "This runs on one date only. Set a reminder instead."
        }
        return nil
    }

    var problem: String? {
        guard kind == .cron else { return nil }
        return Self.cronProblem(cron)
    }

    func words() -> String {
        switch kind {
        case .off: return tr("Off")
        case .day: return tr("Every day {time}", ["time": timeString])
        case .weekday: return tr("Every weekday {time}", ["time": timeString])
        case .week:
            let dayName = Self.weekdays.indices.contains(weekday) ? tr(Self.weekdays[weekday]) : tr("Monday")
            return tr("Every {day} {time}", ["day": dayName, "time": timeString])
        case .month:
            let n = date
            let suffix: String
            if n % 100 >= 11 && n % 100 <= 13 { suffix = "th" }
            else {
                switch n % 10 {
                case 1: suffix = "st"
                case 2: suffix = "nd"
                case 3: suffix = "rd"
                default: suffix = "th"
                }
            }
            let ord = tr("{n}\(suffix)", ["n": n])
            return tr("Every month on the {date} {time}", ["date": ord, "time": timeString])
        case .cron:
            let cleaned = cron.split(whereSeparator: \.isWhitespace).joined(separator: " ")
            return tr("Custom: {cron}", ["cron": cleaned])
        }
    }
}

/// Sheet to configure how often a new chat repeats on a schedule (web/Repeat.tsx).
struct RepeatPickerSheet: View {
    @Binding var schedule: RepeatSchedule
    @Environment(\.dismiss) private var dismiss
    @State private var draft: RepeatSchedule

    init(schedule: Binding<RepeatSchedule>) {
        self._schedule = schedule
        self._draft = State(initialValue: schedule.wrappedValue)
    }

    var body: some View {
        let problem = draft.problem
        NavigationStack {
            Form {
                Section {
                    ForEach(RepeatKind.allCases) { k in
                        Button {
                            draft.kind = k
                        } label: {
                            HStack {
                                Text(tr(k.labelKey)).foregroundStyle(Palette.ink)
                                Spacer()
                                if draft.kind == k {
                                    Image(systemName: "checkmark").foregroundStyle(Palette.live)
                                }
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                if draft.kind != .off {
                    Section {
                        if draft.kind == .cron {
                            VStack(alignment: .leading, spacing: 6) {
                                Text(tr("Cron, local time")).font(.caption).foregroundStyle(Palette.inkMuted)
                                TextField("0 9 * * 1-5", text: $draft.cron)
                                    .font(.body.monospaced())
                                    .textInputAutocapitalization(.never)
                                    .autocorrectionDisabled()
                            }
                        } else {
                            if draft.kind == .week {
                                Picker(tr("Day"), selection: $draft.weekday) {
                                    ForEach(RepeatSchedule.weekdayOrder, id: \.self) { d in
                                        Text(tr(RepeatSchedule.weekdays[d])).tag(d)
                                    }
                                }
                            }
                            if draft.kind == .month {
                                Picker(tr("Day of the month"), selection: $draft.date) {
                                    ForEach(1 ... 28, id: \.self) { d in
                                        Text("\(d)").tag(d)
                                    }
                                }
                            }
                            DatePicker(tr("Time"), selection: $draft.timeDate, displayedComponents: .hourAndMinute)
                        }
                    } footer: {
                        if let problem {
                            Text(tr(problem)).foregroundStyle(.red)
                        } else {
                            Text("\(draft.words()) · \(tr("first run now"))")
                        }
                    }
                } else {
                    Section {} footer: {
                        Text(tr("Runs once, now"))
                    }
                }
            }
            .navigationTitle(tr("Repeat"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(tr("Cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(tr("Done")) {
                        schedule = draft
                        dismiss()
                    }
                    .disabled(problem != nil)
                }
            }
        }
    }
}
