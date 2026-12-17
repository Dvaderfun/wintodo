import SwiftUI
import UniformTypeIdentifiers
@preconcurrency import WintodoShared

struct ListMark: View {
    let list: TaskCollection
    private var color: Color {
        switch list.tone {
        case .blue: .blue
        case .green: .green
        case .plum: .purple
        case .coral: .orange
        default: .accentColor
        }
    }
    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 9).fill(color.opacity(0.15))
            if list.emoji.isEmpty { Mark(name: "lists", size: 18).foregroundStyle(color) }
            else { Text(list.emoji).lineLimit(1) }
        }.frame(width: 32, height: 32).accessibilityHidden(true)
    }
}

struct StepsView: View {
    let board: TaskBoard
    let task: TaskItem
    @ObservedObject var model: OrganizerModel
    @State private var draft = ""
    @State private var editing: String?
    @State private var name = ""
    var body: some View {
        let steps = board.steps(id: task.id)
        Section("Steps") {
            ForEach(steps, id: \.id) { step in
                HStack {
                    Button { model.submit { try await $0.setCompleted(id: step.id, completed: !step.isCompleted) } } label: {
                        Mark(name: step.isCompleted ? "done" : "circle").frame(minWidth: 44, minHeight: 44)
                    }.buttonStyle(.borderless).accessibilityLabel("Completion for \(step.title)")
                        .accessibilityValue(step.isCompleted ? Text("Completed") : Text("Active"))
                    Text(step.title).strikethrough(step.isCompleted)
                    Spacer()
                    Menu {
                        Button("Rename") { name = step.title; editing = step.id }
                        Button("Move up") { model.submit { try await $0.reorderTask(id: step.id, down: false) } }.disabled(step.id == steps.first?.id)
                        Button("Move down") { model.submit { try await $0.reorderTask(id: step.id, down: true) } }.disabled(step.id == steps.last?.id)
                        Button("Delete", role: .destructive) { model.submit { try await $0.deleteTasks(ids: [step.id]) } }
                    } label: { Mark(name: "more").frame(width: 44, height: 44) }.accessibilityLabel("Actions for \(step.title)")
                }
            }
            HStack {
                TextField("New step", text: $draft).submitLabel(.done).onSubmit(add)
                Button(action: add) { Mark(name: "plus").frame(width: 44, height: 44) }
                    .accessibilityLabel("Add step").buttonStyle(.borderless).disabled(draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }.disabled(model.busy)
        .alert("Rename step", isPresented: Binding(get: { editing != nil }, set: { if !$0 { editing = nil } })) {
            TextField("Name", text: $name)
            Button("Save") {
                if let id = editing { model.submit { try await $0.renameStep(id: id, title: name) } }
            }.disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            Button("Cancel", role: .cancel) {}
        }
    }
    private func add() {
        guard !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        model.submit(onSuccess: { _ in draft = "" }) { try await $0.addStep(parentId: task.id, title: draft) }
    }
}

struct DetailActions: View {
    let board: TaskBoard
    let task: TaskItem
    @ObservedObject var model: OrganizerModel
    let deleted: () -> Void
    @State private var confirm = false
    var body: some View {
        Section {
            Menu("Move to list") {
                ForEach(board.collections.filter { $0.id != task.listId }, id: \.id) { list in
                    Button(listTitle(list.id, board)) { model.submit { try await $0.moveTasks(ids: [task.id], toList: list.id) } }
                }
            }.disabled(board.collections.count < 2)
            if let list = board.collection(id: task.listId), list.sort == .manual, !task.isCompleted {
                let siblings = board.activeIn(view: list.id)
                Button("Move up") { model.submit { try await $0.reorderTask(id: task.id, down: list.descending) } }.disabled(siblings.first?.id == task.id)
                Button("Move down") { model.submit { try await $0.reorderTask(id: task.id, down: !list.descending) } }.disabled(siblings.last?.id == task.id)
            }
            Button("Delete task", role: .destructive) { confirm = true }
        }.disabled(model.busy)
        .confirmationDialog("Delete this task and its steps?", isPresented: $confirm) {
            Button("Delete", role: .destructive) { model.submit(onSuccess: { _ in deleted() }) { try await $0.deleteTasks(ids: [task.id]) } }
        } message: { Text("You can undo this in Settings.") }
    }
}

struct ListOptionsView: View {
    let board: TaskBoard
    let list: TaskCollection
    @ObservedObject var model: OrganizerModel
    let deleted: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var emoji: String
    @State private var tone: ListTone
    @State private var group: String?
    @State private var sort: TaskSort
    @State private var reverse: Bool
    @State private var visibility: CompletedVisibility
    @State private var groupName = ""
    @State private var creatingGroup = false
    @State private var confirm = false
    init(board: TaskBoard, list: TaskCollection, model: OrganizerModel, deleted: @escaping () -> Void) {
        self.board = board; self.list = list; self.model = model; self.deleted = deleted
        _name = State(initialValue: list.name); _emoji = State(initialValue: list.emoji)
        _tone = State(initialValue: list.tone); _group = State(initialValue: list.groupId); _sort = State(initialValue: list.sort)
        _reverse = State(initialValue: list.descending); _visibility = State(initialValue: list.visibility)
    }
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    if !list.isDefault {
                        TextField("List name", text: $name); TextField("List emoji", text: $emoji)
                        Picker("Group", selection: $group) {
                            Text("No group").tag(Optional<String>.none)
                            ForEach(board.groups, id: \.id) { Text($0.name).tag(Optional($0.id)) }
                        }
                        Button("New group") { creatingGroup = true }
                    }
                    Picker("List color", selection: $tone) {
                        Text("Default").tag(ListTone.default); Text("Blue").tag(ListTone.blue); Text("Green").tag(ListTone.green)
                        Text("Plum").tag(ListTone.plum); Text("Coral").tag(ListTone.coral)
                        // Keep the saved choice selectable when a desktop calendar uses a wider palette.
                        if ![ListTone.default, .blue, .green, .plum, .coral].contains(list.tone) {
                            Text(verbatim: list.tone.name.capitalized).tag(list.tone)
                        }
                    }
                }
                Section {
                    Picker("Sort by", selection: $sort) {
                        Text("Manual order").tag(TaskSort.manual); Text("Title").tag(TaskSort.title)
                        Text("Due date").tag(TaskSort.due); Text("Important").tag(TaskSort.importance); Text("Date created").tag(TaskSort.created)
                    }
                    Toggle("Reverse order", isOn: $reverse)
                    Picker("Completed", selection: $visibility) {
                        Text("Use app setting").tag(CompletedVisibility.default); Text("Show").tag(CompletedVisibility.show); Text("Hide").tag(CompletedVisibility.hide)
                    }
                }
                if !list.isDefault {
                    let siblings = board.collections.filter { !$0.isDefault && $0.groupId == list.groupId }
                    Section {
                        Button("Move up") { model.submit { try await $0.reorderList(id: list.id, down: false) } }.disabled(siblings.first?.id == list.id)
                        Button("Move down") { model.submit { try await $0.reorderList(id: list.id, down: true) } }.disabled(siblings.last?.id == list.id)
                        Button("Delete list", role: .destructive) { confirm = true }
                    }
                }
            }.disabled(model.busy)
            .navigationTitle("List options").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        model.submit(onSuccess: { _ in dismiss() }) {
                            try await $0.configureList(id: list.id, name: name, emoji: emoji, tone: tone, groupId: group,
                                                       sort: sort, descending: reverse, visibility: visibility)
                        }
                    }.disabled(model.busy || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || emoji.utf16.count > 32)
                }
            }
            .alert("New group", isPresented: $creatingGroup) {
                TextField("Group name", text: $groupName)
                Button("Create") {
                    model.submit(onSuccess: { next in group = next.groups.last?.id; groupName = "" }) { try await $0.createGroup(name: groupName) }
                }.disabled(groupName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                Button("Cancel", role: .cancel) {}
            }
            .confirmationDialog("Delete this list and its tasks?", isPresented: $confirm) {
                Button("Delete", role: .destructive) { model.submit(onSuccess: { _ in deleted() }) { try await $0.deleteList(id: list.id) } }
            } message: { Text("You can undo this in Settings.") }
        }
    }
}

struct TaskSearchView: View {
    let board: TaskBoard
    @ObservedObject var model: OrganizerModel
    let open: (String) -> Void
    @State private var query = ""
    @State private var hits = [String]()
    private struct Request: Hashable { let query: String; let board: ObjectIdentifier }
    var body: some View {
        List {
            let matches = hits.compactMap { board.task(id: $0) }
            ForEach(board.collections, id: \.id) { list in
                let tasks = matches.filter { $0.listId == list.id }
                if !tasks.isEmpty {
                    Section(listTitle(list.id, board)) {
                        ForEach(tasks, id: \.id) { task in Button(task.title) { open(task.id) } }
                    }
                }
            }
            if !query.isEmpty && hits.isEmpty { Text("No matching tasks").foregroundStyle(.secondary) }
        }.navigationTitle("Search")
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search titles, notes or steps")
        .task(id: Request(query: query, board: ObjectIdentifier(board))) {
            let result: [String] = query.isEmpty ? [] : await model.search(query)
            if !Task.isCancelled { hits = result }
        }
    }
}

private let calendarType = UTType(filenameExtension: "ics") ?? .plainText

private struct TaskListDocument: FileDocument {
    static let readableContentTypes: [UTType] = [calendarType]
    let source: String
    init(_ source: String) { self.source = source }
    init(configuration: ReadConfiguration) throws {
        guard let data = configuration.file.regularFileContents, let text = String(data: data, encoding: .utf8) else {
            throw CocoaError(.fileReadCorruptFile)
        }
        source = text
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: Data(source.utf8))
    }
}

private enum CalendarFileError: LocalizedError {
    case tooLarge
    var errorDescription: String? { String(localized: "Choose a calendar smaller than 4 MiB.") }
}

struct CalendarFilesView: View {
    let board: TaskBoard
    @ObservedObject var model: OrganizerModel
    @State private var importing = false
    @State private var exporting = false
    @State private var document: TaskListDocument?
    @State private var filename = ""
    @State private var notice: String?
    @State private var working = false

    var body: some View {
        Section {
            Button("Import task list") { importing = true }
            Menu("Export task list") {
                ForEach(board.collections, id: \.id) { list in
                    Button(listTitle(list.id, board)) {
                        working = true
                        Task {
                            defer { working = false }
                            do {
                                document = TaskListDocument(try await model.calendarFile(list.id))
                                filename = list.name.replacingOccurrences(of: "/", with: "-") + ".ics"
                                exporting = true
                            } catch { notice = error.localizedDescription }
                        }
                    }
                }
            }
        } header: { Text("Calendar files") } footer: {
            Text("Import an .ics file as a new list, or export a list to share. Tasks can include steps, all-day due dates, simple repeats and one reminder set for a specific time. Files with timed due dates or attachments cannot be imported. Reminders are preserved but do not notify you on iOS.")
        }
        .disabled(working)
        .fileImporter(isPresented: $importing, allowedContentTypes: [calendarType, .plainText]) { result in
            do {
                let url = try result.get()
                working = true
                Task {
                    defer { working = false }
                    do {
                        let source = try await Task.detached { try Self.read(url) }.value
                        try await model.importFile(source)
                        notice = String(localized: "Imported as a new list.")
                    } catch { show(error) }
                }
            } catch { show(error) }
        }
        .fileExporter(isPresented: $exporting, document: document, contentType: calendarType, defaultFilename: filename) { result in
            if case let .failure(error) = result { show(error) }
        }
        .alert("Calendar files", isPresented: Binding(get: { notice != nil }, set: { if !$0 { notice = nil } })) {
            Button("OK") { notice = nil }
        } message: { Text(notice ?? "") }
    }

    private func show(_ error: Error) {
        let e = error as NSError
        if e.domain != NSCocoaErrorDomain || e.code != NSUserCancelledError { notice = error.localizedDescription }
    }
    private nonisolated static func read(_ url: URL) throws -> String {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let file = try FileHandle(forReadingFrom: url)
        defer { try? file.close() }
        var data = Data()
        while let chunk = try file.read(upToCount: 8192), !chunk.isEmpty {
            guard data.count + chunk.count <= 4 * 1024 * 1024 else { throw CalendarFileError.tooLarge }
            data.append(chunk)
        }
        guard let result = String(data: data, encoding: .utf8) else { throw CocoaError(.fileReadInapplicableStringEncoding) }
        return result
    }
}

struct SuggestionsView: View {
    let board: TaskBoard
    @ObservedObject var model: OrganizerModel
    @Environment(\.dismiss) private var dismiss
    private func title(_ period: SuggestionPeriod) -> LocalizedStringKey {
        switch period {
        case .earlier: "Earlier"
        case .later: "Later"
        case .today: "Today"
        case .yesterday: "Yesterday"
        case .recent: "Recently added"
        default: "No due date"
        }
    }
    var body: some View {
        let groups = board.suggestions()
        NavigationStack {
            List {
                if groups.isEmpty { Text("You’re all caught up. New suggestions will appear here.") }
                ForEach(groups, id: \.period) { group in
                    Section(title(group.period)) {
                        ForEach(group.items, id: \.id) { task in
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(task.title)
                                    Text(listTitle(task.listId, board)).font(.caption).foregroundStyle(.secondary)
                                    if let date = task.dueDate.flatMap(localDate) { Text(date, style: .date).font(.caption) }
                                }
                                Spacer()
                                Button { model.submit { try await $0.setCompleted(id: task.id, completed: true) } } label: {
                                    Mark(name: "done").frame(width: 44, height: 44)
                                }.buttonStyle(.borderless).accessibilityLabel("Complete \(task.title)")
                                Button { model.submit { try await $0.pinToMyDay(id: task.id) } } label: {
                                    Mark(name: "plus").frame(width: 44, height: 44)
                                }.buttonStyle(.borderless).accessibilityLabel("Add \(task.title) to My Day")
                            }.disabled(model.busy)
                        }
                    }
                }
            }.navigationTitle("Suggestions")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }
}
