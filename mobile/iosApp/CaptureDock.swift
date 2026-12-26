import SwiftUI
@preconcurrency import WintodoShared

struct Mark: View {
    let name: String
    var size: CGFloat = 22
    var body: some View {
        Image("ic_" + name).renderingMode(.template).resizable().scaledToFit()
            .frame(width: size, height: size).accessibilityHidden(true)
    }
}

struct CaptureDock: View {
    let board: TaskBoard
    @ObservedObject var model: OrganizerModel
    let viewID: String
    @Binding var expanded: Bool
    @Namespace private var morph
    @Environment(\.accessibilityReduceMotion) private var reducedMotion
    @FocusState private var titleFocused: Bool
    @State private var title = ""
    @State private var note = ""
    @State private var started = false
    @State private var showsNote = false
    @State private var showsDate = false
    @State private var list: String
    @State private var due: String?
    @State private var pinned: Bool
    @State private var starred: Bool

    init(board: TaskBoard, model: OrganizerModel, viewID: String, expanded: Binding<Bool>) {
        self.board = board; self.model = model; self.viewID = viewID; _expanded = expanded
        let defaults = board.captureDefaults(view: viewID)
        _list = State(initialValue: defaults.listId); _due = State(initialValue: defaults.dueDate)
        _pinned = State(initialValue: defaults.pinned); _starred = State(initialValue: defaults.important)
    }

    private var target: String { board.collection(id: list)?.id ?? board.captureDefaults(view: viewID).listId }
    private func show(_ value: Bool) {
        if value && !started {
            let defaults = board.captureDefaults(view: viewID)
            list = defaults.listId; due = defaults.dueDate; pinned = defaults.pinned; starred = defaults.important; started = true
        }
        if !value { titleFocused = false }
        withAnimation(reducedMotion ? nil : .snappy(duration: 0.28)) { expanded = value }
    }

    var body: some View {
        GeometryReader { geometry in
            ZStack(alignment: .bottomTrailing) {
                if expanded {
                    Color.black.opacity(0.16).onTapGesture { if !model.busy { show(false) } }.accessibilityHidden(true)
                    ViewThatFits(in: .vertical) {
                        editor.fixedSize(horizontal: false, vertical: true)
                        ScrollView { editor }.scrollBounceBehavior(.basedOnSize)
                    }
                    .frame(maxWidth: min(540, geometry.size.width - 24))
                    .background {
                        RoundedRectangle(cornerRadius: 24).fill(.regularMaterial)
                            .matchedGeometryEffect(id: "capture", in: morph)
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 24)).shadow(radius: 8, y: 3)
                    .padding(.horizontal, 12).padding(.bottom, 8)
                    .accessibilityAction(.escape) { show(false) }
                } else {
                    Button { show(true) } label: {
                        Mark(name: "plus", size: 26).foregroundStyle(.white).frame(width: 56, height: 56)
                            .background { Circle().fill(Color.accentColor).matchedGeometryEffect(id: "capture", in: morph) }
                    }
                    .buttonStyle(.plain).shadow(radius: 4, y: 2).accessibilityLabel("New task").padding(16)
                }
            }.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
        }
        .sheet(isPresented: $showsDate) {
            NavigationStack {
                DatePicker("Due date", selection: Binding(get: { localDate(due ?? board.today) ?? Date() },
                    set: { due = civilDate($0) }), displayedComponents: .date)
                    .datePickerStyle(.graphical).padding()
                    .navigationTitle("Due date").navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("Remove date") { due = nil; showsDate = false }
                        }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Done") { if due == nil { due = board.today }; showsDate = false }
                        }
                    }
            }.presentationDetents([.medium, .large])
        }
    }

    private var editor: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Menu {
                    Picker("List", selection: $list) {
                        ForEach(board.collections, id: \.id) { Text(listTitle($0.id, board)).tag($0.id) }
                    }
                } label: {
                    HStack(spacing: 6) { Mark(name: "lists", size: 18); Text(listTitle(target, board)).font(.subheadline.bold()).lineLimit(2) }
                }.accessibilityLabel("Destination: \(listTitle(target, board))")
                Spacer()
                Button { show(false) } label: { Mark(name: "close", size: 20).frame(minWidth: 44, minHeight: 44) }
                    .accessibilityLabel("Close task editor")
            }
            TextField("What needs doing?", text: $title)
                .font(.title2.weight(.semibold)).focused($titleFocused).submitLabel(.done).onSubmit(save)
                .task { titleFocused = true }
            if showsNote { TextField("Notes", text: $note, axis: .vertical).lineLimit(1...4) }
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 6) { options }.fixedSize(horizontal: true, vertical: false)
                VStack(alignment: .leading, spacing: 6) { options }
            }
            Divider()
            HStack {
                Button { showsNote.toggle() } label: {
                    HStack(spacing: 6) { Mark(name: "note", size: 18); Text(showsNote ? "Hide note" : "Add note") }
                }
                Spacer()
                Button("Add task", action: save).buttonStyle(.borderedProminent)
                    .disabled(title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }.padding(.horizontal, 16).padding(.vertical, 10).disabled(model.busy)
    }

    @ViewBuilder private var options: some View {
        Button { showsDate = true } label: {
            HStack(spacing: 4) {
                Mark(name: "calendar", size: 16)
                if let date = due.flatMap(localDate) { Text(date.formatted(date: .abbreviated, time: .omitted)) } else { Text("Due date") }
            }
        }.buttonStyle(.bordered)
        Toggle(isOn: $pinned) { HStack(spacing: 4) { Mark(name: "day", size: 16); Text("My Day") } }.toggleStyle(.button)
        Toggle(isOn: $starred) { HStack(spacing: 4) { Mark(name: starred ? "star" : "star_outline", size: 16); Text("Important") } }.toggleStyle(.button)
    }

    private func save() {
        guard !model.busy, !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        let defaults = board.captureDefaults(view: viewID)
        model.submit(onSuccess: { _ in
            show(false); started = false; title = ""; note = ""; showsNote = false
            list = defaults.listId; due = defaults.dueDate; pinned = defaults.pinned; starred = defaults.important
        }) {
            try await $0.captureTask(listId: target, title: title, notes: note, dueDate: due, important: starred, pin: pinned)
        }
    }
}
