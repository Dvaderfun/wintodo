import Foundation
import SwiftUI
@preconcurrency import WintodoShared

@main
struct WintodoApp: App {
    @StateObject private var model = OrganizerModel()
    var body: some Scene {
        WindowGroup { OrganizerView(model: model) }
    }
}

@MainActor
final class OrganizerModel: ObservableObject {
    @Published private(set) var board: TaskBoard?
    @Published private(set) var busy = false
    @Published var failed = false
    private var repository: TaskRepository?
    private var refreshAfterWrite = false

    private func store() throws -> TaskRepository {
        if let repository { return repository }
        let directory = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                                    appropriateFor: nil, create: true)
        let opened = TaskRepository(path: directory.appendingPathComponent("organizer.sqlite").path)
        repository = opened
        return opened
    }

    func calendarFile(_ id: String) async throws -> String { try await store().exportCalendar(list: id) }
    func importFile(_ source: String) async throws {
        _ = try await store().importCalendar(source: source, fallbackName: String(localized: "Imported tasks"))
        refresh()
    }

    func search(_ query: String) async -> [String] {
        do { return try await store().searchTaskIds(query: query) }
        catch { if !Task.isCancelled { failed = true }; return [] }
    }

    func refresh() {
        if busy { refreshAfterWrite = true }
        else { submit { try await $0.load() } }
    }

    func submit(onSuccess: @escaping (TaskBoard) -> Void = { _ in },
                _ operation: @escaping @MainActor (TaskRepository) async throws -> TaskBoard) {
        guard !busy else { return }
        busy = true
        Task {
            do {
                let next = try await operation(store())
                board = next
                onSuccess(next)
            } catch {
                failed = true
            }
            busy = false
            if refreshAfterWrite { refreshAfterWrite = false; refresh() }
        }
    }
}

private enum Route: Hashable {
    case list(String), detail(String), settings, search
}

@MainActor let views = TaskViews.shared

@MainActor func listTitle(_ id: String, _ board: TaskBoard) -> String {
    switch id {
    case views.myDay: return String(localized: "My Day")
    case views.important: return String(localized: "Important")
    case views.planned: return String(localized: "Planned")
    case views.all: return String(localized: "All tasks")
    case views.completed: return String(localized: "Completed")
    default:
        if let list = board.collection(id: id), !list.isDefault { return list.name }
        return String(localized: "Tasks")
    }
}

// Keep the Gregorian calendar day in storage; DatePicker needs a local Date for display only.
func localDate(_ iso: String) -> Date? {
    let parts = iso.split(separator: "-").compactMap { Int($0) }
    guard parts.count == 3 else { return nil }
    return Calendar(identifier: .gregorian).date(from: DateComponents(year: parts[0], month: parts[1], day: parts[2], hour: 12))
}

func civilDate(_ date: Date) -> String {
    let parts = Calendar(identifier: .gregorian).dateComponents([.year, .month, .day], from: date)
    return String(format: "%04d-%02d-%02d", parts.year!, parts.month!, parts.day!)
}

private struct OrganizerView: View {
    @ObservedObject var model: OrganizerModel
    @Environment(\.scenePhase) private var scenePhase
    @State private var path = [Route]()
    @State private var creatingList = false
    @State private var listName = ""
    @State private var undoOffer: String?

    private var colorScheme: ColorScheme? {
        switch model.board?.appearance {
        case .light: return .light
        case .dark: return .dark
        default: return nil
        }
    }

    var body: some View {
        NavigationStack(path: $path) {
            Group {
                if let board = model.board { home(board) }
                else if model.busy { ProgressView() }
                else { Button("Try again") { model.refresh() } }
            }
            .navigationTitle("Lists")
            .navigationDestination(for: Route.self) { route in
                if let board = model.board {
                    switch route {
                    case .search: TaskSearchView(board: board, model: model) { path.append(.detail($0)) }
                    case .settings: Preferences(board: board, model: model)
                    case .list(let id): CollectionView(board: board, model: model, viewID: id) { path.append(.detail($0)) }.id(id)
                    case .detail(let id):
                        if let task = board.task(id: id) { Details(board: board, model: model, task: task).id(id) }
                    }
                }
            }
        }
        .safeAreaInset(edge: .bottom) {
            if let token = undoOffer {
                HStack {
                    Text("Deleted"); Spacer()
                    Button("Undo") { model.submit { try await $0.undoDelete(token: token) } }.disabled(model.busy)
                }.padding().background(.bar)
            }
        }
        .onChange(of: model.board?.undoToken) { _, value in undoOffer = value }
        .task(id: undoOffer) {
            guard undoOffer != nil else { return }
            try? await Task.sleep(for: .seconds(6))
            if !Task.isCancelled { undoOffer = nil }
        }
        .preferredColorScheme(colorScheme)
        .onChange(of: scenePhase, initial: true) { _, phase in if phase == .active { model.refresh() } }
        .onReceive(NotificationCenter.default.publisher(for: .NSCalendarDayChanged)) { _ in model.refresh() }
        .onReceive(NotificationCenter.default.publisher(for: .NSSystemTimeZoneDidChange)) { _ in model.refresh() }
        .alert("Couldn’t access your tasks", isPresented: $model.failed) {
            Button("OK") {}
        } message: { Text("Check the available storage on this device and try again.") }
    }

    private func home(_ board: TaskBoard) -> some View {
        List {
            Section {
                NavigationLink(value: Route.list(views.myDay)) {
                    HStack {
                        Mark(name: "day", size: 34).foregroundStyle(.tint)
                        VStack(alignment: .leading) {
                            Text("My Day").font(.title2.bold())
                            if let day = localDate(board.today) { Text(day, format: .dateTime.weekday(.wide).month().day()).foregroundStyle(.secondary) }
                        }
                        Spacer()
                        Text("\(board.count(view: views.myDay))").foregroundStyle(.secondary).monospacedDigit()
                    }.padding(.vertical, 6)
                }
            }
            Section {
                link(views.important, symbol: "star_outline", board: board)
                link(views.planned, symbol: "calendar", board: board)
                link(views.all, symbol: "lists", board: board)
                link(views.completed, symbol: "done", board: board)
            }
            Section("My lists") {
                ForEach(board.collections.filter { $0.groupId == nil }, id: \.id) { list in link(list.id, symbol: "lists", board: board) }
                Button { listName = ""; creatingList = true } label: { Label { Text("New list") } icon: { Mark(name: "plus") } }
            }
            ForEach(board.groups, id: \.id) { group in
                let members = board.collections.filter { $0.groupId == group.id }
                if !members.isEmpty {
                    Section(group.name) { ForEach(members, id: \.id) { link($0.id, symbol: "lists", board: board) } }
                }
            }
        }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                NavigationLink(value: Route.search) { Mark(name: "search") }.accessibilityLabel("Search")
            }
            ToolbarItem(placement: .topBarTrailing) {
                NavigationLink(value: Route.settings) { Mark(name: "settings") }.accessibilityLabel("Settings")
            }
        }
        .sheet(isPresented: $creatingList) {
            NavigationStack {
                Form { TextField("List name", text: $listName) }
                    .navigationTitle("New list").navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) { Button("Cancel") { creatingList = false }.disabled(model.busy) }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Create") {
                                let name = listName
                                model.submit(onSuccess: { next in
                                    creatingList = false
                                    if let list = next.collections.last { path.append(.list(list.id)) }
                                }) { try await $0.createList(name: name) }
                            }.disabled(model.busy || listName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                        }
                    }
            }.presentationDetents([.medium, .large])
        }
    }

    private func link(_ id: String, symbol: String, board: TaskBoard) -> some View {
        NavigationLink(value: Route.list(id)) {
            HStack {
                Label { Text(listTitle(id, board)) } icon: {
                    if let list = board.collection(id: id) { ListMark(list: list) } else { Mark(name: symbol) }
                }
                Spacer()
                Text("\(board.count(view: id))").foregroundStyle(.secondary).monospacedDigit()
            }
        }
    }
}

private struct Preferences: View {
    let board: TaskBoard
    @ObservedObject var model: OrganizerModel

    var body: some View {
        Form {
            Section("Appearance") {
                Picker("Appearance", selection: Binding(get: { board.appearance }, set: { value in
                    model.submit { try await $0.setAppearance(value: value) }
                })) {
                    Text("Follow system").tag(Appearance.system)
                    Text("Light").tag(Appearance.light)
                    Text("Dark").tag(Appearance.dark)
                }.pickerStyle(.inline).labelsHidden()
            }
            Section {
                Toggle("Show completed tasks in lists", isOn: Binding(get: { board.showCompleted }, set: { value in
                    model.submit { try await $0.setShowCompleted(value: value) }
                }))
            } header: { Text("Task lists") } footer: { Text("The Completed list always keeps your finished tasks.") }
            if let token = board.undoToken { Section { Button("Undo last deletion") { model.submit { try await $0.undoDelete(token: token) } } } }
            Section {
                Picker("First day of week", selection: Binding(get: { board.firstWeekday }, set: { value in
                    model.submit { try await $0.setFirstWeekday(iso: value) }
                })) {
                    Text("Follow system").tag(Int32(0))
                    ForEach(1...7, id: \.self) { day in
                        Text(Calendar.autoupdatingCurrent.standaloneWeekdaySymbols[day % 7]).tag(Int32(day))
                    }
                }
            }
            CalendarFilesView(board: board, model: model)
            Section("About") {
                NavigationLink("Material Symbols Rounded · Apache 2.0") {
                    ScrollView {
                        if let url = Bundle.main.url(forResource: "MaterialSymbols-LICENSE", withExtension: "txt"),
                           let license = try? String(contentsOf: url, encoding: .utf8) {
                            Text(verbatim: license).font(.footnote).padding()
                        }
                    }.navigationTitle("Icon licence")
                }
            }
        }.disabled(model.busy).navigationTitle("Settings")
    }
}

private struct CollectionView: View {
    let board: TaskBoard
    @ObservedObject var model: OrganizerModel
    let viewID: String
    let openTask: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var expanded = false
    @State private var showSuggestions = false
    @State private var showOptions = false
    @State private var selecting = false
    @State private var selected = Set<String>()
    @State private var confirmDelete = false

    var body: some View {
        let firstDay = Int32((Calendar.autoupdatingCurrent.firstWeekday + 5) % 7 + 1)
        let planned = viewID == views.planned ? board.plannedSections(firstWeekdayIso: firstDay) : []
        let active = viewID == views.planned ? [] : board.activeIn(view: viewID)
        let completed = board.completedIn(view: viewID)
        List {
            if active.isEmpty && planned.isEmpty && completed.isEmpty {
                ContentUnavailableView { Label { Text("No tasks here yet") } icon: { Mark(name: "steps", size: 34) } } description: { Text(emptyHint) }
            }
            ForEach(active, id: \.id) { task in row(task) }
            ForEach(planned, id: \.period) { section in
                Section(periodTitle(section.period)) {
                    ForEach(section.items, id: \.id) { task in row(task) }
                }
            }
            if !completed.isEmpty {
                Section {
                    if !board.completedCollapsed(view: viewID) {
                        ForEach(completed, id: \.id) { task in row(task) }
                    }
                } header: {
                    if viewID != views.completed {
                        Button {
                            model.submit { try await $0.setCompletedCollapsed(view: viewID, collapsed: !board.completedCollapsed(view: viewID)) }
                        } label: {
                            HStack { Text("Completed (\(completed.count))"); Mark(name: "expand", size: 16).rotationEffect(.degrees(board.completedCollapsed(view: viewID) ? -90 : 0)) }
                        }
                    }
                }
            }
        }
        .contentMargins(.bottom, viewID == views.completed || selecting ? 8 : 82, for: .scrollContent)
        .accessibilityHidden(expanded)
        .overlay(alignment: .bottomTrailing) {
            if viewID != views.completed && !selecting {
                CaptureDock(board: board, model: model, viewID: viewID, expanded: $expanded)
            }
        }
        .navigationTitle(listTitle(viewID, board))
        .toolbar {
            if !expanded {
                if viewID == views.myDay && !selecting {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button { showSuggestions = true } label: { Mark(name: "bulb") }.accessibilityLabel("Suggestions")
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    if selecting {
                        Button("Done") { endSelection() }
                    } else {
                        Menu {
                            if board.collection(id: viewID) != nil { Button("List options") { showOptions = true } }
                            Button("Select tasks") { selecting = true }
                                .disabled(active.isEmpty && planned.isEmpty && completed.isEmpty)
                        } label: { Mark(name: "more") }.accessibilityLabel("List actions")
                    }
                }
                if selecting {
                    ToolbarItem(placement: .bottomBar) {
                        Menu {
                            Button("Complete") { applyCompletion(true) }
                            Button("Reopen") { applyCompletion(false) }
                            Menu("Move to list") {
                                ForEach(board.collections, id: \.id) { dest in
                                    Button(listTitle(dest.id, board)) {
                                        model.submit(onSuccess: { _ in endSelection() }) { try await $0.moveTasks(ids: Array(selected), toList: dest.id) }
                                    }
                                }
                            }
                            Button("Delete", role: .destructive) { confirmDelete = true }
                        } label: { Text("Actions (\(selected.count))") }.disabled(selected.isEmpty || model.busy)
                    }
                }
            }
        }
        .sheet(isPresented: $showSuggestions) { SuggestionsView(board: board, model: model) }
        .sheet(isPresented: $showOptions) {
            if let list = board.collection(id: viewID) {
                ListOptionsView(board: board, list: list, model: model) { showOptions = false; dismiss() }
            }
        }
        .confirmationDialog("Delete the selected tasks and their steps?", isPresented: $confirmDelete) {
            Button("Delete", role: .destructive) {
                model.submit(onSuccess: { _ in endSelection() }) { try await $0.deleteTasks(ids: Array(selected)) }
            }
        } message: { Text("You can undo this in Settings.") }
    }

    private func endSelection() { selected.removeAll(); selecting = false }
    private func applyCompletion(_ value: Bool) {
        model.submit(onSuccess: { _ in endSelection() }) { try await $0.completeTasks(ids: Array(selected), completed: value) }
    }

    private var emptyHint: LocalizedStringKey {
        switch viewID {
        case views.myDay: "Add a task here or give one today’s date."
        case views.important: "Star a task to find it here."
        case views.planned: "Tasks with a due date appear here."
        case views.completed: "Tasks you finish appear here."
        default: "Use the add button to create your first task."
        }
    }

    private func periodTitle(_ period: PlannedPeriod) -> LocalizedStringKey {
        switch period {
        case .overdue: "Overdue"
        case .today: "Today"
        case .tomorrow: "Tomorrow"
        case .week: "This week"
        default: "Later"
        }
    }

    @ViewBuilder private func row(_ task: TaskItem) -> some View {
        if selecting {
            Button {
                if selected.contains(task.id) { selected.remove(task.id) } else { selected.insert(task.id) }
            } label: { HStack { Mark(name: selected.contains(task.id) ? "done" : "circle"); Text(task.title) } }
                .accessibilityAddTraits(selected.contains(task.id) ? .isSelected : [])
        } else { taskRow(task) }
    }

    private func taskRow(_ task: TaskItem) -> some View {
        HStack(spacing: 4) {
            Button {
                model.submit { try await $0.setCompleted(id: task.id, completed: !task.isCompleted) }
            } label: { Mark(name: task.isCompleted ? "done" : "circle").frame(minWidth: 44, minHeight: 44) }
            .buttonStyle(.borderless).disabled(model.busy)
            .accessibilityLabel("Completion for \(task.title)").accessibilityValue(task.isCompleted ? Text("Completed") : Text("Active"))

            Button { openTask(task.id) } label: {
                VStack(alignment: .leading, spacing: 2) {
                    Text(task.title).strikethrough(task.isCompleted)
                    if viewID != task.listId { Text(listTitle(task.listId, board)).font(.caption).foregroundStyle(.secondary) }
                    if let due = task.dueDate.flatMap(localDate) {
                        Text("Due \(due.formatted(date: .abbreviated, time: .omitted))").font(.caption).foregroundStyle(.secondary)
                    }
                    let steps = board.steps(id: task.id)
                    if !steps.isEmpty { Text("\(steps.filter { $0.isCompleted }.count) of \(steps.count) steps").font(.caption).foregroundStyle(.secondary) }
                    if !task.notes.isEmpty { Label { Text("Notes") } icon: { Mark(name: "note", size: 14) }.font(.caption).foregroundStyle(.secondary) }
                }.frame(maxWidth: .infinity, minHeight: 44, alignment: .leading).contentShape(Rectangle())
            }.buttonStyle(.plain)
            Button {
                model.submit { try await $0.setImportant(id: task.id, important: !task.isImportant) }
            } label: { Mark(name: task.isImportant ? "star" : "star_outline").frame(minWidth: 44, minHeight: 44) }
            .buttonStyle(.borderless).disabled(model.busy)
            .accessibilityLabel("Importance for \(task.title)").accessibilityValue(task.isImportant ? Text("Important") : Text("Not important"))
        }
    }
}

private struct Details: View {
    let board: TaskBoard
    @ObservedObject var model: OrganizerModel
    let task: TaskItem
    @Environment(\.dismiss) private var dismiss
    @State private var title: String
    @State private var notes: String
    @State private var deadline: String?
    @State private var dayChange = DayChange.keep

    init(board: TaskBoard, model: OrganizerModel, task: TaskItem) {
        self.board = board; self.model = model; self.task = task
        _title = State(initialValue: task.title)
        _notes = State(initialValue: task.notes)
        _deadline = State(initialValue: task.dueDate)
    }

    var body: some View {
        Form {
            Section { TextField("Title", text: $title) } header: { Text(listTitle(task.listId, board)) }
            Section {
                Toggle(isOn: Binding(get: {
                    if dayChange == .keep { return task.belongsToDay(day: board.today, deadline: deadline) }
                    return dayChange == .add
                }, set: { value in
                    dayChange = value == task.belongsToDay(day: board.today, deadline: deadline) ? .keep : (value ? .add : .remove)
                })) { Label { Text("My Day") } icon: { Mark(name: "day") } }
                if let deadline, let date = localDate(deadline) {
                    DatePicker("Due date", selection: Binding(get: { date }, set: { self.deadline = civilDate($0) }), displayedComponents: .date)
                    Button("Remove date") { self.deadline = nil }
                } else {
                    Button { deadline = board.today } label: { Label { Text("Add due date") } icon: { Mark(name: "calendar") } }
                }
            }
            StepsView(board: board, task: task, model: model)
            Section("Notes") { TextField("Notes", text: $notes, axis: .vertical).lineLimit(3...10) }
            DetailActions(board: board, task: task, model: model) { dismiss() }
        }
        .navigationTitle("Task details").navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Save") {
                    model.submit(onSuccess: { _ in dismiss() }) {
                        try await $0.saveDetails(id: task.id, title: title, notes: notes, dueDate: deadline, dayChange: dayChange)
                    }
                }.disabled(model.busy || title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
    }
}
