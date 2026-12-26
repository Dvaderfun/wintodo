# Wintodo — Visual Design Specification

> Read this **before writing any XAML**. Every number here is deliberate.
> Where this file and a WinUI default disagree, this file wins — unless the
> `winui-design` skill forbids it, in which case the skill wins and you record
> the deviation in the relevant plan or PR.
>
> **The v1 target is a faithful Microsoft To Do clone.** Same layout, same
> hierarchy, same rhythm — rebuilt in current Fluent (Mica, layer fills, Segoe
> UI Variable, WinUI 3 type ramp) rather than the older UWP look To Do still
> ships. Do not invent new navigation patterns. Do not get creative in v1.

---

## 0. Non-negotiable rules

1. **No hardcoded colours.** `{ThemeResource <Name>Brush}` at every usage site.
   The only exception is user-chosen list theme colours (§9.3), which come from
   the database and are still applied through a brush resource.
2. **No hardcoded corner radii.** `{StaticResource ControlCornerRadius}` (4 px)
   for in-page controls, `{StaticResource OverlayCornerRadius}` (8 px) for
   cards, dialogs, flyouts.
3. **No raw `FontSize` / `FontWeight`.** Use the type ramp styles (§9.2).
   `SemiBold` is the heaviest weight in this app; `Bold` is never used.
4. **Every spacing and size value is a multiple of 4.**
5. **No `IValueConverter`.** `x:Bind` to static functions in code-behind.
6. **No floating centred cards on an empty background.** Content fills the window.
7. **No custom `ControlTemplate`** for a standard control when a `Style` will do.
   The completion circle (§3.4) is the one sanctioned template override.
8. Three theme dictionaries always: `x:Key="Light"`, `x:Key="Dark"`,
   `x:Key="HighContrast"`. Never `x:Key="Default"`.
9. **An icon column is 20 px, not 16.** `FontIcon`/`SymbolIcon` render at 20 px;
   a 16 px `ColumnDefinition` slices them on both sides.
10. **A 32 × 32 icon button needs `Padding="0"`.** `SubtleButtonStyle` inherits
   the 11 px horizontal control padding, which leaves 10 px of content box and
   slices the glyph. `TaskSubtleToggleButtonStyle` already zeroes it; every
   plain `Button`/`ToggleButton` sized 32 × 32 must set it explicitly.

---

## 1. Window

| Property | Value |
|---|---|
| Default size | **1180 × 820** DIPs |
| Minimum size | **640 × 480** DIPs |
| Backdrop | `MicaBackdrop` `Kind="Base"` on `MainWindow` |
| Title bar | `ExtendsContentIntoTitleBar = true` + `Microsoft.UI.Xaml.Controls.TitleBar` |
| Corner | System default (Windows 11 rounds it) |
| Persistence | Size, position, maximised state, and last-selected list restored on launch |

`AppWindow` placement uses **physical pixels**. Before the first show,
`MainWindow` converts saved dimensions from DIPs using the destination
display's scale and fits the window to its work area. The 1180 × 820 DIP size
is the fallback when no valid saved bounds exist. A maximized session opens
maximized with its normal rectangle preserved for Restore Down. Store and
other non-preview Release builds show the shell first and fill the saved
list from local data. In the [Debug and private DEV trial](adr/ADR-026-branded-startup-preview.md),
the same window shows Glide while the first view loads. Native caption
buttons remain available; the logo does not take focus.

Never set `Width`/`Height` on the root `Grid` to size the window — that clips
content instead.

### 1.1 Title bar

Height 48. Three regions inside the `TitleBar` control:

```
[ 16 ] icon 16px [ 12 ] "Wintodo" BodyStrong [ * ] AutoSuggestBox (max 460, min 240) [ * ] [ caption buttons ]
```

- Icon: `IconSource` on the `TitleBar`, 16 px.
- Title: `Title` property. Subtitle unused in v1.
- Search box: centred, `AutoSuggestBox`, `PlaceholderText="Search"`, query icon
  `Search`, corner radius `ControlCornerRadius`, background
  `ControlFillColorDefaultBrush`, no border until focus.
  High Contrast keeps a 1 px `SystemColorWindowTextColorBrush` border on both
  the wide search box and the compact search flyout.
- Below 900 px window width the search box collapses to a 32 × 32 icon button
  that expands the box as a flyout (§6).

---

## 2. Shell layout

`ShellPage` is a single `Grid`, three columns, no nested scroll hosts.

```
Column 0: NavigationView pane   Auto (OpenPaneLength 300)
Column 1: TaskListView          *          (min 400)
Column 2: TaskDetailView        360        (x:Load deferred, collapsed until a task is selected)
```

Surfaces, back to front:

| Surface | Fill | Notes |
|---|---|---|
| Window | Mica Base | Wallpaper shows through |
| Nav pane | **Transparent** | Mica reads through — this is the whole point of Mica |
| List pane | **Transparent** | Same |
| Detail pane | `SolidBackgroundFillColorTertiaryBrush` | Opaque layer, 8 px radius, 1 px `CardStrokeColorDefaultBrush`, 8 px margin from window edges |
| Task rows | `CardBackgroundFillColorDefaultBrush` | See §3.3 |
| Flyouts / menus | `AcrylicBackgroundFillColorDefaultBrush` + `SurfaceStrokeColorFlyoutBrush` | Transient surfaces only |
| Dialogs | WinUI default `ContentDialog` + `SmokeFillColorDefaultBrush` scrim | |

The detail pane is a **layer**, not acrylic. Acrylic is for transient surfaces
(flyouts, menus); a persistent side pane on acrylic looks wrong and costs more
to composite.

No rule between list pane and detail pane — the detail pane's own card border
and 8 px margin do that job. A rule there reads as a second container wrapping
the card. The nav pane is separated by the `NavigationView` content frame, not
by an authored border, so `ShellDividerBrush` is currently unused.

---

## 3. List pane (centre)

Width `*`, horizontal padding **24**, top padding **16**, bottom padding **0**
(the list scrolls to the window bottom edge).

### 3.1 Header

```
┌──────────────────────────────────────────────────────────────┐
│  My Day                                    [Sort ▾] [⋯]      │   height 64
│  Thursday, 30 July                                            │   (subtitle only on My Day)
└──────────────────────────────────────────────────────────────┘
```

- Title: `TitleTextBlockStyle` (28 px SemiBold). Foreground is the list's theme
  colour brush (§9.3), or `TextFillColorPrimaryBrush` for smart lists without a
  theme.
  Fixed-category and user-list display titles use tight text line bounds so
  their visible letters center with the glyph or dot in the 44 px icon slot.
  The user-list title button stretches to that 44 px row so descenders
  (`g`, `y`, `р`, `у`) below the tight baseline are not clipped. The unset user-list dot has a 4 px top margin within its centered slot,
  lowering its visible center 2 px for owner-requested optical alignment.
  Emoji and the hover affordance keep their existing placement.
- Editable in place on click for user lists (turns into a borderless `TextBox`,
  commits on `Enter` / focus loss, `Esc` cancels). In the hybrid DEV preview,
  the editor reads the displayed title's effective font size and weight. The
  pinned WinUI styles already use the same `XamlAutoFontFamily` for both;
  optical margin trimming remains on the displayed TextBlock.
- A 44 px icon button precedes an editable user-list title. It shows the
  selected emoji; when unset, a 16 px theme-colour dot matches navigation and
  the button has no idle border. Hover or keyboard focus reveals the Fluent
  Emoji affordance. The button remains keyboard-focusable and accessible by
  its existing name. In High Contrast, the idle dot uses system window text
  colour against the header background. Owner approved UX-15 on 2026-10-18;
  see the amendment to ADR-009. Its flyout
  presents a six-column preset emoji grid plus `Clear icon`; choosing an item
  keeps an active title editor open and updates the header and nav row together.
- Important, Planned, All, Completed, and the pinned default Tasks list place
  their matching navigation glyph in the same 44 px header slot. My Day omits
  the header glyph so its dated heading remains compact. Fixed glyphs are
  decorative and the title remains the accessible page heading; search and
  Settings stay text-only. Task counts are never shown in the page header.
- Subtitle (`CaptionTextBlockStyle`, `TextFillColorSecondaryBrush`): only on
  My Day, showing today's date.
- Right side: `Sort` `DropDownButton` (text + chevron) and a `⋯` `Button`
  (32 × 32, `Subtle` style) share the title and icon's vertical center. The
  `⋯` button opens the list menu: Rename, Change theme,
  Change icon, Show/hide completed, Print, Duplicate, Export `.ics`, Delete list.
- Sorting at the list's default shows only the compact `Sort` button. When
  sorting differs, show a compact `Sorted by …` chip below the header, with
  direction and a 32 × 32 reset button. Reset restores both the actual default
  mode and direction: Manual ascending for My Day and user lists (including
  Tasks), Importance ascending for Important, Due date ascending for Planned,
  and the existing date ordering for All and Completed (Creation date mode,
  direction not reversed; Completed orders newest completions first).
  Completed ignores mode choices in its query, so only reversing its direction
  makes its ordering non-default. Keep all existing sort AutomationIds and menu
  choices. User-list sort settings, including reset, persist; smart-list sorts
  retain their existing session/navigation behavior.
  Owner acknowledged UX-14 on 2026-10-18; see ADR-014.
- Header spacing to composer: **16**. On My Day, measure from the bottom of
  the last date line to the top of the composer (or the sort chip when shown).
  The date and its margin collapse together on lists without a subtitle.

### 3.2 Add-task composer

Pinned directly under the header. Never inside the scrolling `ListView`.

```
┌──────────────────────────────────────────────────────────────┐
│  ⊕   Add a task                                               │   height 48 collapsed
└──────────────────────────────────────────────────────────────┘
```

Focused state stays **one row of 48** — the chips appear inline on the right,
never on a second line:

```
┌──────────────────────────────────────────────────────────────┐
│  ○   Buy tickets      [☰ Tasks ▾] [📅] [🔔] [🔁] │ [Add]      │
└──────────────────────────────────────────────────────────────┘
```

- Container: `CardBackgroundFillColorDefaultBrush`, 1 px
  `CardStrokeColorDefaultBrush`, `ControlCornerRadius`, padding `8,0`,
  4 px column spacing.
- Leading slot is 32 × 32: the `Add` glyph (`E710`) in the list theme colour when
  collapsed, cross-fading to an empty completion circle (the same 20 px ring the
  task row uses) when the composer is focused. Driven by
  `VisualStateManager` states on the container plus `ScalarTransition` (120 ms).
- `TextBox`: `BorderThickness="0"`, transparent background in every state
  (`TextControlBorderThemeThicknessFocused` and the focused/pointer-over
  background brushes are overridden locally), `PlaceholderText="Add a task"`,
  `AcceptsReturn="False"`.
- Centring the composer text needs `MinHeight="0"`, symmetric `Padding="4"`, and
  `VerticalAlignment="Center"`. `VerticalContentAlignment` does **nothing** on a
  `TextBox`: the template's `ContentElement` and placeholder only bind `Padding`,
  and text is top-aligned inside the control, so any `MinHeight` slack pushes the
  glyphs above the row centre.
- `Enter` commits and **keeps focus** in the box for rapid entry. `Esc` collapses
  and clears.
- Chips are `DropDownButton`s with `Subtle` style, 8 px padding, 4 px spacing.
  A chip shows its glyph only; when its value is set it also shows a
  `CaptionTextBlockStyle` label ("Today", "Daily", the reminder time). Each
  flyout carries a `Clear` item.
- The first chip is the **target list picker**, shown only on smart lists. It
  names the list the new task will be filed under and lets the user change it.
  The default is always the default list ("Tasks"); a different choice applies
  to that one task and then resets. On a user list the picker is hidden — the
  target is that list.
- A 1 px `DividerStrokeColorDefaultBrush` rule separates the chips from `Add`.
- The `Add` button is `AccentButtonStyle`, right-aligned, enabled only when the
  text is non-empty.
- Chips are `x:Load`-deferred and slide in 12 px from the right on focus.
- When the composer itself is narrower than 880 DIPs (including when detail
  opens or is resized), the chips move into a single `Task options` flyout
  beside `Add`. Its submenus retain the list, due-date, reminder, repeat and
  Clear actions. The input and Add button stay on the same 48 px row. Inline
  chips return at wider sizes; selected-value labels are capped at 72 DIPs
  so they cannot consume the text field. Drafts and options survive resizing.
- Composer to list spacing: **12**, including while scrolling. An untitled group
  of active tasks reserves no header space, even near the Completed section.

Smart lists prefill the new task so it lands where it was typed:

| List | Prefill |
|---|---|
| My Day | Pinned today or due today, respecting same-day removal |
| Important | `Priority = High` |
| Planned | Due chip preset to **Today** |
| All / user list | Nothing |
| Completed | Composer hidden — a completed task cannot be composed |

The **Suggestions** lightbulb sits immediately before the My Day overflow menu.
Header actions have 8 DIPs between visible buttons; on other lists, Sort and
the overflow menu are adjacent. The My Day date has its own row across the
list header so the actions cannot crop it when Suggestions is open.
The sidebar shares the My Day theme background. Its list scrolls to the
bottom and right edges; row actions stay 20 DIPs inside the right edge to
leave room for the expanded scrollbar. Overdue dates use the theme's
critical text color.
The sidebar lists overdue tasks under **Earlier**, future tasks in due-date
order under **Later**, due-today tasks removed from My Day, and undated tasks
pinned yesterday. **Recently added** shows remaining tasks created today or
up to three local calendar days ago. Other undated tasks appear under
**No Due Date**. Tasks already in
My Day, completed tasks, cancelled tasks, and steps are excluded. Each row can
add the task to My Day or complete it with the empty completion circle without
closing the sidebar. Escape and the close button return keyboard focus to the
lightbulb. Selecting a task from the main list closes Suggestions and leaves
focus on the selected task.

My Day shows tasks manually added today and tasks due today in the local
calendar. Removing a task hides it from My Day for the current day and keeps
its due date. Changing a due date from the list also updates My Day and the
open task detail. Completing a recurring task that was included only because
it was due today removes it once its next occurrence falls on another day.
A task manually added to My Day stays there for the day. All-day deadlines
keep the same calendar date in Planned, row labels, and screen-reader text.

The task itself is always created in a real user list (the picker target), never
in a smart list. A first-run database is seeded with one list, `Tasks`, and the
last list can never be deleted away — deleting it recreates `Tasks`.

### 3.3 Task row

The single most important control in the app. Get it exactly right.

The row card comes from a custom `ListViewItem` `ControlTemplate`, not from the
default `ListViewItemPresenter`: the presenter draws its background, border, and
selection fill square whatever `CornerRadius` or `ListViewItemCornerRadius` say,
which left rows visibly squarer than the composer directly above them. The
template is a `Border` (card chrome) + overlay `Border` (hover/pressed/selected
fill) + `ContentPresenter`, with `CommonStates`, `DisabledStates`, and
`DragStates`. This is the second sanctioned template override, alongside §3.4.

```
┌────────────────────────────────────────────────────────────────┐
│  ○   Buy tickets for the show                            ☆     │  height 52
│      Work · Due Tomorrow · 2 of 3 · 🔁                          │  (metadata line only when non-empty)
└────────────────────────────────────────────────────────────────┘
```

| Property | Value |
|---|---|
| Container | `ListViewItem`, `CardBackgroundFillColorDefaultBrush`, `ControlCornerRadius`, 1 px `CardStrokeColorDefaultBrush` |
| Height | **52** with metadata, **44** without. `MinHeight`, never fixed `Height` — the title wraps to 2 lines max |
| Vertical gap between rows | **4** (`ListView` item margin `0,0,0,4`) |
| Inner padding | `12,8,12,8` |
| Grid columns | `[32 completion] [12 gap] [* content] [8 gap] [32 star]` |
| Title | `BodyTextBlockStyle`, `TextFillColorPrimaryBrush`, `TextTrimming="CharacterEllipsis"`, `MaxLines="2"` |
| Metadata | `CaptionTextBlockStyle`, `TextFillColorSecondaryBrush`, single line, ellipsised, 2 px above baseline gap |
| Hover | Background → `CardBackgroundFillColorSecondaryBrush` |
| Pressed | Background → `SubtleFillColorTertiaryBrush` |
| Selected (hybrid DEV preview) | Keep the card and its existing fill; add the Gallery's system-accent pill, 4 DIPs from the inside left edge, 3 × 16 DIPs at rest and 3 × 10 while pressed. Light and Dark use WinUI's `ListViewItemSelectionIndicator*` brushes and radius. High Contrast uses system ButtonText on the retained ButtonFace backplate; disabled retains WinUI's GrayText. |
| Activation | Clicking a row selects it and opens detail; Ctrl+click toggles membership and Esc clears selection |
| Drag-over | 2 px accent insertion line, 4 px inset |

Cards and group headers align with the composer. The native vertical scrollbar
uses the 24-DIP space after the cards, before the edge of the pane or the
Suggestions sidebar. Showing or expanding the scrollbar does not resize the cards.
The task list reuses offscreen rows and binds each new card's content as it is
prepared, including during fast scrolling. The inline title editor is created
only while that task is being renamed.
When a mouse delivers multiple whole vertical wheel notches together, the task
list combines their displacement for the next frame and lays out the destination
cards before that frame is presented. A smaller vertical packet that arrives
before that frame contributes its distance too. Standalone ordinary wheel steps,
touch gestures, modified and horizontal scrolling, and the native scrollbars
keep their normal behavior.

The marker dimensions come from Microsoft's
[`ListViewBaseItemChrome`](https://github.com/microsoft/microsoft-ui-xaml/blob/main/dxaml/xcp/core/core/elements/ListViewBaseItemChrome.cpp)
(`s_selectionIndicatorSize`, `s_selectionIndicatorMargin` and
`s_selectionIndicatorHeightShrinkage`); 3 and 10 describe the glyph, not
layout spacing. Wintodo retains its own card template with one decorative
marker in its selected states. It uses the normal-row pill size even on
taller, wrapped rows; it does not replace the card with the full presenter.

Task rows use a grouped `CollectionViewSource`; WinUI's built-in
`CanReorderItems` does not support grouped sources. The custom row containers
start a drag with the task UID, and the list handles drops at an active-row
boundary. Completed rows and non-manual lists cannot be reordered. The view
model applies the move and persists order after the routed drop has finished.

Task mutations update stable grouped collections in place. Group header counts,
names and expansion bind to observable metadata. Selection stays on a completed
task as it moves into Completed; its group expands to keep it addressable.
Viewport restoration cancels on new input, and preserves keyboard focus even
when the selected completed container is virtualized outside the viewport.
The item panel keeps its scroll offset during mutations so it does not compete
with the view's anchor correction. Restoration waits for row transitions only
when they are enabled and realizes a recycled anchor before correcting it.

**Element budget: 12 or fewer visual elements.** Every element costs working set
× visible rows × recycling headroom. Do not add decorative borders.

Metadata segments, joined with ` · `, in this order, omitting empties:
1. List name — only in smart lists (My Day, Important, Planned, All, Search).
2. Due date — "Today", "Tomorrow", "Yesterday", weekday name within 7 days,
   otherwise `d MMM`. Overdue renders in `SystemFillColorCriticalBrush`;
   due today renders in the list theme colour.
3. Reminder — bell glyph + time.
4. Steps progress — "2 of 3".
5. Repeat glyph.
6. Note glyph — only if a note exists.
7. Attachment glyph + count.
8. "My Day" indicator — shown outside My Day when the task belongs to My Day
   today. The row, navigation count, and open detail refresh at local midnight.

Precompute this string in the item ViewModel. **Never** compose it in the
`DataTemplate` with multiple bindings and converters.

### 3.4 Completion circle

The one place a custom `ControlTemplate` is sanctioned. Base it on `CheckBox`.

| State | Rendering |
|---|---|
| Unchecked | 20 px circle, 1.5 px `ControlStrokeColorDefaultBrush` ring, transparent fill |
| Unchecked + row hover | Ring → `TextFillColorSecondaryBrush`, a 12 px `CheckMark` (`E73E`) glyph at 40% opacity appears inside |
| Unchecked + pressed | Ring → `TextFillColorTertiaryBrush`, circle scales to 0.9 |
| Checked | Circle filled with the list theme colour, 12 px `CheckMark` in `TextOnAccentFillColorPrimaryBrush` |
| Disabled | `ControlStrokeColorDefaultBrush` at disabled opacity |
| High contrast | `SystemColorWindowTextColorBrush` ring; checked = `SystemColorHighlightColorBrush` fill + `SystemColorHighlightTextColorBrush` glyph |

Hit target is **32 × 32** even though the circle is 20 px.

### 3.5 Importance star

- 16 px `FontIcon`. Off: `FavoriteStar` (`E734`), `TextFillColorSecondaryBrush`.
  On: `FavoriteStarFill` (`E735`), list theme colour.
- Hit target 32 × 32. `ToggleButton` with `Subtle` style.
- `AutomationProperties.Name` = "Mark as important" / "Remove importance".
- Off-state star is visible only on row hover, focus, or when the row is
  selected — matching To Do. Always visible when on.

### 3.6 Completed section

Below the incomplete rows, separated by **16**.

```
  ▾  Completed   4
```

- A content-width `ToggleButton` header: 40 px tall, 12 px horizontal padding,
  `CardBackgroundFillColorDefaultBrush`, `ControlCornerRadius`, and 8 px between
  chevron, label, and count. Checked state stays neutral rather than using an
  accent fill; hover uses `CardBackgroundFillColorSecondaryBrush`.
- Chevron: `ChevronDown` (`E70D`) / `ChevronRight` (`E76C`) at
  `ControlContentThemeFontSize`; label `BodyStrongTextBlockStyle`; count in
  `TextFillColorSecondaryBrush`.
- Completed row text content: opacity **0.6**, title
  `TextDecorations="Strikethrough"`, metadata hidden except the completion
  date. The completion circle and importance control stay at full opacity.
- Section collapsed state persists per list.
- The section itself is `x:Load`-deferred until first expansion.

### 3.7 Grouping (Planned smart list)

Planned groups by due bucket with sticky headers:
Overdue · Today · Tomorrow · This week · Later · No date.
Header: `BodyStrongTextBlockStyle`, 32 px tall, 8 px top margin, count in
`TextFillColorSecondaryBrush`. "Overdue" header text uses
`SystemFillColorCriticalBrush`.

### 3.8 Multi-select

The grouped `ListView` uses Extended selection. Click selects one task,
Ctrl+click toggles a task, and Shift+click or Shift+↑/↓ selects a range.
Ctrl+A selects tasks in the focused group. The detail pane opens for exactly
one selected task and closes when multiple tasks are selected. Esc clears the
selection. UI Automation exposes the native SelectionPattern and selection
changes announce the count.

Right-clicking a selected row keeps the selection; an unselected row becomes
the selection. Context actions apply to all selected tasks: complete/incomplete,
importance, My Day, due date (Today / Tomorrow / Pick a date), move and delete.
Mixed selections apply the positive action; the inverse appears when all tasks
already have the state. Bulk writes commit in one transaction and publish one
store notification. Bulk delete respects confirmation and offers one undo entry
restoring all deleted tasks. Dragging selected tasks onto a navigation list
moves the selection; manual row reordering remains a single-task operation.
Dropping tasks onto My Day adds them for the current day; dropping onto
Important marks them important. The drag caption states "Add to My Day" or
"Mark as important". These actions retain the real list and apply to the
whole dragged selection. Repeating a drop keeps the property set.

---

## 4. Navigation pane (left)

`NavigationView`, `PaneDisplayMode="Auto"`, `OpenPaneLength="300"`,
`CompactModeThresholdWidth="640"`, `ExpandedModeThresholdWidth="900"`,
`IsBackButtonVisible="Collapsed"`, `IsSettingsVisible="True"`.
Pane background transparent (Mica shows through). Item corner radius
`ControlCornerRadius`; selection indicator is the WinUI default 3 px pill.
Startup chooses `NavigationView.SelectedItem` after loading the saved list,
falling back to My Day on a fresh database. Do not preselect an individual
item in XAML: its local `IsSelected` flag can survive saved-list restoration
and leave two highlighted items.

```
┌───────────────────────────────┐
│                               │
│  ☀  My Day                 3  │   ← smart lists, fixed order
│  ★  Important              7  │
│  📅 Planned                5  │
│  ≡  All                   42  │
│  ✓  Completed             18  │
│  ⌂  Tasks                 12  │   ← default list, pinned, never in a group
│  ───────────────────────────  │   1px DividerStrokeColorDefaultBrush, 8px margin
│  ▾ Work                       │   ← list group, collapsible
│    ▪ Sprint 12             4  │
│    ▪ Backlog              12  │
│  ▪ Personal                6  │
│  ▪ Shopping                2  │
│                               │
│  ─────────────────────────── │
│  ⊕  New list        [⊞ group] │   ← PaneFooter
└───────────────────────────────┘
```

| Element | Spec |
|---|---|
| Item height | **40** |
| Item content | 20 px icon column + 12 px gap + `BodyTextBlockStyle` label + `*` + count badge using `CaptionTextBlockStyle`, `SubtleFillColorSecondaryBrush`, and `ControlCornerRadius` |
| User list icon | The selected emoji in Segoe UI Emoji, or a centred 16 px filled circle in that list's theme colour when no emoji is set — **not** a generic list glyph |
| Count | Root tasks only (steps excluded). Every expanded-pane navigation count uses the same neutral rectangular `InfoBadge`: 24 px high, minimum 32 px wide, `ControlCornerRadius`, aligned right, hidden when 0, and hidden with labels in compact/minimal mode so it never overlays an icon. Completed counts completed roots; all other categories count incomplete roots matching that category's filter |
| Default list | Pinned directly below Completed, above the divider, with the `Home` glyph instead of a colour dot. Never renameable, deletable, draggable, groupable, or reorderable — it has no pane context menu, and its title renders as static text rather than the rename button. Colour and background stay editable |
| User lists | Top-level `MenuItems` below the divider — never nested under a "Lists" parent |
| Groups | `NavigationViewItem` with children, expander chevron, drag lists in/out. Drop a grouped list onto an ungrouped one, or use its "Remove from group" context item, to take it out |
| Reorder | Drag within the user-lists section only; smart lists and the default list are fixed |
| Pane footer | "New list" `Button` with `Add` glyph, full width, `Subtle` style, height 40; plus a 32 × 32 "New group" icon button |

Smart-list glyphs (verify each code against the Segoe Fluent Icons reference
before use — names are authoritative, codes are the starting point):

| List | Glyph name | Code |
|---|---|---|
| My Day | Brightness | `E706` |
| Important | FavoriteStar | `E734` |
| Planned | Calendar | `E787` |
| All | List | `E8FD` |
| Completed | Completed | `E930` |
| Tasks (default list) | Home | `E80F` |

The pane navigation glyphs are outlined, not filled — the filled star (`E735`)
stays reserved for a task row whose importance is actually set.

---

## 5. Detail pane (right)

User-resizable, **360 px by default**, `x:Load`-deferred,
`SolidBackgroundFillColorTertiaryBrush`, 8 px radius, 1 px `CardStrokeColorDefaultBrush`,
8 px margin from the window edges, internal padding 16.

A 12 px `ContentSizer` (`CommunityToolkit.WinUI.Controls.Sizers`) sits on the
pane's left edge: drag it, or focus it and use the arrow keys. The width is
clamped to a **320 px minimum** and an upper limit of
`min(content width - 320, 960)` recomputed on every `ContentGrid` resize, so the
drag always leaves the list usable and grows with the window. The width persists
in `appearance.detail_pane_width` after the drag or a pause in keyboard resizing;
an orderly window close flushes the final width. A narrower window constrains
the visible pane without replacing that preference. During a resize a list photo
stays visible at its existing decode size until the layout settles. The responsive states must **not** set
`DetailHost.Width` — that value is a two-way `x:Bind` to the shell view model
and a `Setter` would fight the binding.

```
┌──────────────────────────────────────┐
│                                   ✕  │  close pane
│  ○  Buy tickets for the show      ☆  │  title block
│  ────────────────────────────────── │
│  ○  Check seat map                   │  steps
│  ○  Ask about the discount           │
│  ⊕  Next step                        │
│  ────────────────────────────────── │
│  ☀  Added to My Day               ✕  │  action rows
│  🔔 Remind me                     ▸  │
│  📅 Due Tomorrow                  ✕  │
│  🔁 Repeats weekly                ✕  │
│  ────────────────────────────────── │
│  📎 Add file                         │
│  ┌────────────────────────────────┐  │
│  │ Add note                       │  │  note field
│  └────────────────────────────────┘  │
│                                       │
│  Created Tue, 28 Jul            🗑    │  footer, pinned to bottom
└──────────────────────────────────────┘
```

| Region | Spec |
|---|---|
| Pane controls | Close `✕` (`Cancel` `E711`) has a 32 × 32 target in its own row at the top right. It dismisses the pane and leaves the task in its list. |
| Title block | Below Close: completion circle (24 px here, larger than in rows) + multi-line `TextBox`, `BodyLargeTextBlockStyle`, borderless, transparent, `AcceptsReturn="True"`, `TextWrapping="Wrap"`, **`UpdateSourceTrigger=PropertyChanged`**; importance star at the right of the title row |
| Steps | Each: 20 px circle + borderless `TextBox` + `✕` on hover. Height 36. Drag-reorder. Completed steps: 0.6 opacity + strikethrough. "Next step" row has an `Add` glyph and creates a step on `Enter`, keeping focus for the next one |
| Action rows | Height 40, `Subtle` `Button`, full width, `[20px glyph][12 gap][label *][trailing]`, **4 px apart** so each hover fill reads as its own button. Unset: label is the action ("Remind me"), glyph **and** label `TextFillColorSecondaryBrush`. Set: label is the value ("Due Tomorrow"), glyph and label `ListAccentBrush`, trailing `✕` clears it. Driven by one `VisualStateGroup` per row (`StateTrigger` on `IsMyDay` / `HasReminder` / `HasDue` / `HasRepeat`) so the brushes re-resolve on theme change |
| Separators | 1 px `DividerStrokeColorDefaultBrush`, 12 px vertical margins |
| Note | `TextBox`, `MinHeight="88"`, `AcceptsReturn`, `TextWrapping="Wrap"`, `ControlFillColorDefaultBrush`, autosaves 500 ms after the last keystroke. Empty notes stay compact; a focused note with text can occupy spare height above the pinned footer. |
| Attachments | Row per file: 16 px glyph + name (ellipsised) + size in caption + remove. Click opens with the shell |
| Footer | Pinned to the bottom, `CaptionTextBlockStyle` / `TextFillColorSecondaryBrush` created-date on the left, `Delete` (`E74D`) 32 × 32 icon button on the right |

The steps `ListView` owns drag initiation and the reorder drop target; do not
set `CanDrag` or `AllowDrop` on its individual containers. Its source is an
observable collection so native reorder operations update the displayed order
before the drag-completed handler persists it. Add/delete updates that collection
in place. An unsubmitted Next step draft belongs to its task for the current
session and returns when that task is reopened.

Deleting a task confirms first when **Confirm before deleting** is on — from the
row context menu, the `Delete` key, or the detail footer. One `ContentDialog` (`Todo.Dialog.DeleteTask`) names
the task, defaults to **Cancel**, and only then runs the delete plus its undo
snackbar. `Todo.Dialog.DeleteList` defaults to Cancel for the same reason.

Date/time picking uses a `DropDownButton` → `MenuFlyout` with quick options
(Today · Tomorrow · Next week · **Pick a date**), where "Pick a date" swaps in a
`CalendarDatePicker` + `TimePicker` inside the same flyout. Never open a modal
dialog for a date.

Repeat editor flyout: `RadioButtons` (Daily · Weekdays · Weekly · Monthly ·
Yearly · Custom). "Custom" reveals a `NumberBox` ("every N") + a period
`ComboBox` + a weekday `ToggleButton` row for weekly.

Choosing Repeat in the composer or detail pane sets a missing due date to
**Today**, with no time of day. An existing due date and time stay as chosen.
Completing an occurrence advances the same task to its next scheduled date:
a weekly task due today stays open and becomes due the same weekday next week.
Clearing Repeat leaves the due date in place.

---

## 6. Responsive behaviour

`VisualStateManager` with `AdaptiveTrigger` on the `ShellPage` root. Never set
these properties from code-behind.

| Window width | Behaviour |
|---|---|
| ≥ 1100 | All three panes side by side. Detail pane inline at 360 |
| 900 – 1099 | Detail pane becomes an **overlay** on the right (still 360 wide, `ThemeShadow`, dims nothing), list pane keeps full width beneath |
| 640 – 899 | Nav pane → `PaneDisplayMode="LeftCompact"` (48 px icon rail); search box in the title bar collapses to an icon; detail pane stays an overlay |
| < 640 | Nav pane → `LeftMinimal` (hamburger, pane overlays); detail pane overlays full width minus 48 |

The window minimum is 640 × 480, so no state below that is needed.

### 6.1 Share-only window (ADR-015)

Selecting Wintodo in Windows Share automatically saves text or an HTTP(S) link
to Tasks. A 480 × 320 DIP native window uses standard title/body text and a
ProgressRing, then closes after persistence and broker completion. A localized
InfoBar and Close command handle failures; there is no list picker or editor.
The normal main window is not opened. Standard theme brushes and type-ramp
styles apply in Light, Dark and High Contrast.

---

## 7. Motion

Completing from a list row shows a 5 s "Completed · Undo" snackbar, including
recurring occurrence completion; completion in the detail pane stays quiet.
Ctrl+Z retains the row-completion entry after snackbar expiry. Owner authorized
finishing and verifying UX-10 on 2026-10-18 after delegating its assessment.

Prefer built-in theme transitions — they respect the user's reduce-motion
setting automatically. For explicit animations, check
`UISettings.AnimationsEnabled` and skip when false.

| Interaction | Animation |
|---|---|
| Startup logo → ready view (private trial) | Fade the full logo surface away over **240 ms** with sine ease-in-out. Enable input immediately. Skip the fade when Windows animations are off. |
| Switch list | Content fade 0 → 1 over **150 ms** + 8 px upward translate, `CubicBezier(0.1, 0.9, 0.2, 1)`. **Not** `NavigationThemeTransition` — no `Frame` involved |
| Detail pane open | After protecting any outgoing draft, show the selected row's title and completion/importance state immediately, without an entrance delay. Only the editor for that same task may replace this read-only header. |
| Detail pane close | Content reverses over **150 ms** while the surface stays opaque, then the pane collapses |
| Row added | `AddDeleteThemeTransition` on the `ListView` |
| Row removed | Same, plus a 5 s undo snackbar |
| Complete a task | Circle scales 0.8 → 1.0 with a spring (damping 0.6, period 40 ms); check glyph fades in over 100 ms; row opacity 1 → 0.6 and strikethrough over 200 ms; **250 ms later** the row animates into the Completed section |
| Uncomplete | Reverse, no delay |
| Star toggle | Glyph scales 1 → 1.25 → 1 over 200 ms |
| Composer focus | Leading glyph cross-fades to the completion ring over 120 ms; chips enter 12 px from the right |
| Nav pane selection | WinUI's built-in indicator animation — do not override |
| Hover on rows | `PointerOverThemeAnimation` defaults; no custom timing |
| Undo snackbar | Slides up 24 px + fades in over 200 ms; auto-dismisses at 5 s with a 200 ms fade |

Connected animations are **not** used — there is no page navigation to connect.

Completion/check fades and undo entrance/exit are visual-state transitions.
The row resets motion when recycled; circle springs and star bounces follow
visual-state changes. The list observes Windows animation-setting changes while
open, reads the current setting for each completion command, skips the
completion/viewport delays when effects are disabled, and enables
the built-in row transitions specifically for completion moves while retaining
the viewport capture from §3.3. When preserving selection, the grouped move is
instant so native transition scrolling cannot pull a focused completed task into
view; circle/text feedback remains animated. The snackbar remains loaded for its exit fade.
The circle spring transforms the decorative 20 px circle only; its interactive
32 × 32 checkbox remains fixed throughout completion feedback.

---

## 8. Keyboard

Every one of these is a `KeyboardAccelerator` and appears in a shortcuts dialog
reachable from the list menu and from `Ctrl+?`. Hovering over a task or button
does not show a shortcut for the surrounding view. Icon buttons can still show
a tooltip describing their action.

| Shortcut | Action |
|---|---|
| `Ctrl+N` | Focus the add-task composer |
| `Ctrl+L` | New list |
| `Ctrl+Shift+L` | New list group |
| `Ctrl+F` / `Ctrl+E` | Focus search |
| `Ctrl+1` … `Ctrl+5` | My Day / Important / Planned / All / Completed |
| `Ctrl+,` | Settings |
| `Ctrl+?` | Keyboard shortcuts |
| `↑` / `↓` | Move row selection |
| `Space` | Complete/incomplete the selected tasks |
| `Shift+↑` / `Shift+↓` | Extend the task selection |
| `Ctrl+A` | Select all tasks in the current group |
| `Enter` | Open the detail pane for the selected row |
| `Esc` | Clear task selection / close detail pane → clear search → collapse composer (in that order) |
| `Ctrl+I` | Toggle importance for the selected tasks |
| `Ctrl+T` | Add/remove the selected tasks from My Day |
| `Ctrl+Shift+D` | Open the due-date picker |
| `Ctrl+Shift+R` | Open the reminder picker |
| `F2` | Rename the selected list, or edit the selected task title inline |
| `Delete` | Delete the selected tasks (dialog if *Confirm before deleting* is on, then one undo snackbar) |
| `Ctrl+Z` | Undo the last destructive action |
| `Alt+↑` / `Alt+↓` | Move the selected task up/down in manual sort order |
| `Tab` / `Shift+Tab` | *(M11)* Demote / promote a task in the tree |

Undo uses one session history of at most 20 entries for task/list/step deletion,
task moves, cleared due/reminder/repeat fields, and bulk actions. The five-second
snackbar shows the newest entry; expiry hides it but Ctrl+Z retains the history.
Switching lists retains history. Text editors keep their native Ctrl+Z behavior.
Remote sync changes discard affected entries. Failed reverts remain retryable.

`Esc` ordering matters — implement it as an explicit fall-through chain, not
three competing handlers.

---

## 9. Tokens

### 9.1 Brushes

Use only these. Justify any exception in the relevant plan or PR.

| Purpose | Brush |
|---|---|
| Primary text | `TextFillColorPrimaryBrush` |
| Secondary text, metadata | `TextFillColorSecondaryBrush` |
| Disabled text | `TextFillColorDisabledBrush` |
| Text on accent | `TextOnAccentFillColorPrimaryBrush` |
| Hyperlink / accent text | `AccentTextFillColorPrimaryBrush` |
| Row / card background | `CardBackgroundFillColorDefaultBrush` |
| Row hover | `CardBackgroundFillColorSecondaryBrush` |
| Row selected | `SubtleFillColorSecondaryBrush` |
| Row pressed | `SubtleFillColorTertiaryBrush` |
| Detail pane surface | `SolidBackgroundFillColorTertiaryBrush` |
| Input field fill | `ControlFillColorDefaultBrush` |
| Focused input fill | `ControlFillColorInputActiveBrush` |
| Card / pane border | `CardStrokeColorDefaultBrush` |
| Control border | `ControlStrokeColorDefaultBrush` |
| Divider | `DividerStrokeColorDefaultBrush` |
| Flyout background | `AcrylicBackgroundFillColorDefaultBrush` |
| Flyout border | `SurfaceStrokeColorFlyoutBrush` |
| Dialog scrim | `SmokeFillColorDefaultBrush` |
| Primary button | `AccentFillColorDefaultBrush` / `Secondary` / `Tertiary` / `Disabled` |
| Overdue / error | `SystemFillColorCriticalBrush` |
| Success | `SystemFillColorSuccessBrush` |

### 9.2 Type

| Style | Used for |
|---|---|
| `TitleTextBlockStyle` | List header title |
| `SubtitleTextBlockStyle` | Settings section headers, dialog titles |
| `BodyLargeTextBlockStyle` | Detail-pane task title |
| `BodyStrongTextBlockStyle` | Completed-section header, group headers, empty-state title |
| `BodyTextBlockStyle` | Task titles, nav labels, step text, notes |
| `CaptionTextBlockStyle` | Metadata line, counts, dates, chip labels, footers |

Nothing smaller than `CaptionTextBlockStyle` (12 px). Never re-declare an
inherited property in a `BasedOn` style.

### 9.3 List theme colours

Twelve options, matching To Do's palette. Stored per list in the database as an
enum, **not** as a hex string — the actual colour resolves per theme so contrast
holds in both Light and Dark.

`Blue` (default) · `Red` · `Orange` · `Yellow` · `Green` · `Teal` · `Lime` ·
`Purple` · `Pink` · `Olive` · `Graphite` · `Navy`

Rules:
- Each enum value maps to a Light hex and a Dark hex, both ≥ **4.5:1** contrast
  against their surface. Do not reuse one hex across themes.
- The shell keeps a `ListAccentBrush` in each theme dictionary. Changing lists
  updates the existing brush in each palette so already-visible task rows change
  with it. Smart lists use the window's system accent shade: Dark2 in Light,
  Light3 in Dark. The completion circle and its checkmark must switch palettes
  together, even when the app theme differs from Windows.
- **High Contrast ignores list colours entirely.** `ListAccentBrush` redirects to
  `SystemColorHighlightColorBrush`. This is a hard requirement, not a nicety.
- The colours live in `Themes/Colors.xaml` inside the Light/Dark/HighContrast
  dictionaries — never inline in a view.

### 9.4 List background themes

Optional background image for persisted lists and fixed categories (the To Do
"themes" feature), rendered behind the list pane at 12% opacity with the Mica
still visible at the edges. Each fixed category stores its selection in
`settings` because it has no `lists` row. Its navigation and header glyph use
the selected theme's accent colour; when no background is selected, each fixed
category uses its semantic accent. Appearance settings include a toggle that
returns fixed-category glyphs to the neutral foreground without changing the
selected background. The header glyph and its tint change together, before
tasks finish loading. Switching between Light and Dark updates the existing
sidebar icons in place, using the window's palette even when it differs from
the Windows theme.

- Ship 8 built-in images, each ≤ 200 KB, as `ms-appx` assets.
- Decode at display size: set `BitmapImage.DecodePixelWidth` to the actual pane
  width. Never decode at source resolution.
- Exactly one decoded image is held at a time; switching lists disposes the
  previous.
- Off by default. If the memory budget in `PLAN.md` §7 is threatened, this is the
  first feature to cut.

### 9.5 User list emoji icons

An emoji icon is optional metadata independent of the list theme colour.

- The icon button beside the editable title opens the primary preset picker.
  `Change icon > Custom emoji` in the list menu opens a `ContentDialog` with a
  labelled `TextBox` for emoji outside the preset set; `Remove icon` and the
  picker footer restore the colour dot without changing the list theme.
- Accept exactly one extended Unicode grapheme cluster, including joined family,
  profession, skin-tone, keycap, and flag sequences. The stored value is limited
  to 32 UTF-16 code units.
- Render with Segoe UI Emoji in the header and the nav pane's stable 20 px icon
  column. The navigation item's accessible name excludes the emoji and includes
  the list name plus its nonzero incomplete-task count.
- The default Tasks list always renders Home and cannot receive a custom icon.
- Emoji are user content and retain their native colour in High Contrast. The
  fallback dot uses `SystemColorWindowTextColorBrush` when unselected and
  `SystemColorHighlightTextColorBrush` when selected; it follows the navigation
  item's selection state.

---

## 10. Empty states

Centred in the list pane, vertically at 40% height (not 50% — it reads better).
48 px `FontIcon` in `TextFillColorTertiaryBrush`, 16 px gap, title in
`BodyStrongTextBlockStyle`, 4 px gap, subtitle in `CaptionTextBlockStyle` /
`TextFillColorSecondaryBrush`, max width 320, centre-aligned.

Each empty state is `x:Load`-deferred.

| View | Glyph | Title | Subtitle |
|---|---|---|---|
| My Day (empty) | Brightness | "Focus on your day" | "Add tasks you want to get done today." |
| Important | FavoriteStar | "Nothing important yet" | "Star a task to see it here." |
| Planned | Calendar | "Nothing planned" | "Tasks with a due date show up here." |
| All | List | "No tasks yet" | "Add your first task to get started." |
| Completed | Completed | "Nothing completed yet" | "Finished tasks land here." |
| User list (empty) | Add | "This list is empty" | "Add a task above." |
| Search (no results) | Search | "No results for \"{query}\"" | "Try a different word." |
| No lists at all (first run) | Add | "Welcome" | "Create your first list to get started." + an `AccentButton` "New list" |

### 10.1 Onboarding Welcome (ADR-016)

A fresh database (`onboarding.completed` unset, no tasks, only the default
list) shows `WelcomeView` in the list pane instead of the task list. The
shell paints first; nothing blocks startup. The layout follows the empty
states: an accent `EmptyStateIconSize` glyph, a Subtitle title and a
secondary-text subtitle. Below them, in a column at most 560 wide, sit two
`SettingsCard`s, each with an action button (a clickable card exposes no
Invoke pattern to UI Automation): **Microsoft To Do** opens the import
wizard and **iCalendar file** opens the `.ics` picker. A centred **Start fresh**
button follows. Starting fresh, finishing an import, or choosing any
navigation item dismisses Welcome for good. Cancelling the `.ics` picker or
preview leaves Welcome visible; it is completed only after the import applies.

### 10.2 Import wizard

`ImportWizardView` replaces the list pane content. A title and polite “Step n
of 4 · name” caption precede the scrolling content; the current actions stay
in a fixed footer. Sign in, Choose, Review and Import each have a Level2 heading.
Step changes focus Sign in, the first list checkbox, Import, then Go to my tasks.
Enter invokes the primary action; Escape goes Back on Review and cancels elsewhere.

Connect shows all previous imports. Reading reports completed list counts and
visible Microsoft retry waits. Choose shows open/completed counts, a three-state
Select all, live list/task totals, prior-import and merge hints, flagged-email
context and selected attachment count/size. No selection explains disabled Continue.

Review groups nonzero counts into Will add, Will update and Left as they are.
Possible duplicate titles (up to 50) and per-list counts expand in place; duplicates
stay skipped unless Import them anyway is on. Preview has inline progress and Cancel.
Preserved repeats, renamed empty titles and acknowledged reminders are reported.

Done uses a success/informational InfoBar, the same grouped summary, Copy details
(account/date/version/counts only) and Open My Day. Removal always confirms created
counts, defaults to Cancel and explains that updates to existing tasks stay.
Its primary and Cancel buttons expose `Todo.Import.RemoveConfirm.Primary` and
`Todo.Import.RemoveConfirm.Close` throughout the dialog lifetime.

Errors show a titled InfoBar with retry/sign-in actions. Administrator link copying
requires a work tenant claim; its URL remains owner-verify. AutomationIds remain
Todo.Import.* and Todo.Welcome.*. During a busy-window close, confirmation cancels
read/download or waits for the saving transaction before closing.

---

## 11. Accessibility

- `AutomationProperties.AutomationId` on **every** interactive element, named
  `Todo.<Area>.<Element>` — e.g. `Todo.Nav.NewListButton`,
  `Todo.List.AddTaskBox`, `Todo.Row.CompleteToggle`, `Todo.Detail.TitleBox`.
  The `winapp ui` test suite depends on these; treat them as API.
- `AutomationProperties.Name` on every icon-only control.
- A task row's accessible name is the full sentence:
  *"Buy tickets for the show, due tomorrow, important, 2 of 3 steps complete,
  in Work"* — not just the title.
- Completing a task raises
  `AutomationPeer.RaiseNotificationEvent(..., "Buy tickets completed")`.
- Semantic controls only. A clickable `Border` or `TextBlock` is a bug.
- `HighContrastAdjustment = None` at app level; the theme dictionaries do the work.
- Focus visuals must be visible on every surface in all three themes —
  check the completion circle and the star specifically, they are the easiest to
  get wrong on a card background.
- The list header's icon picker and title button have no resting border in
  High Contrast. Their system keyboard focus outlines remain visible.
- Minimum hit target 32 × 32 for every interactive element, including the
  completion circle and star.

Display dates, times, numbers and weekday names use the culture named by the
MRT-resolved `App_FormattingCulture` string, initialised before view models or
Windows integration services are created. Each translation sets that resource
to its own language tag; a missing or invalid tag falls back to
`CultureInfo.CurrentUICulture`. Planned and calendar pickers use the Tasks
week-start preference;
“Use system setting” follows the Windows regional format.

---

## 12. Settings page

Single scrolling page, `Frame`-navigated, `SettingsCard` /
`SettingsExpander` from `CommunityToolkit.WinUI.Controls.SettingsControls`.
Sections are 24 DIPs apart, with a 12-DIP right gutter for the scrollbar.
The scroll viewport reaches the bottom of the pane; a 12-DIP inset follows
the final card inside the scrolling content.

The page title is a level-one UI Automation heading; each section title is
level two. Appearance changes apply immediately. If saving fails, a dismissible
inline error explains that the change may not survive a restart. Saving the
last outstanding preference clears the error.

Sections: **Appearance** (theme: System/Light/Dark; density: Comfortable/Compact;
show list backgrounds; colour fixed-category icons) · **Tasks** (default reminder time; week starts on;
confirm before delete; add new tasks to the top; move starred tasks to the top) · **My Day** (reset time —
default midnight) · **Notifications** (enable reminders; default snooze;
launch at login) · **Data** (import `.ics`, export all, database location,
database size, **Import from Microsoft To Do**) · **About** (version, GitHub link, licences).

Completed tasks already have their own section (§3.6), so a “move completed
to bottom” preference would be redundant.

Tasks preferences are shared typed values loaded from the existing settings
table: `tasks.confirm_before_delete` (default `true`),
`tasks.default_reminder_time` (invariant `HH:mm`, default `09:00`),
`tasks.week_start` (`system` or Sunday `0` through Saturday `6`),
`tasks.add_new_to_top` and `tasks.move_starred_to_top` (both default `false`).
The ordering preferences apply to manually sorted real lists and root tasks.
Turning off confirmation skips the task dialog; the undo snackbar still appears.

Notification preferences share one typed `NotificationPreferences` instance
between Settings and Windows integration: `notifications.enabled` defaults to
`true`; `notifications.default_snooze` accepts `10`, `60` or `tomorrow`
(default `10`). Disabling removes scheduled notifications while preserving
stored alarms. Re-enabling reschedules them; changing snooze updates the
preselection in pending toast payloads. Launch at login stays in Notifications.

Data lists every imported Microsoft account and its local import date.
Data shows the resolved database path and file size from `StoreStats`, with
a Show in Explorer command. File size uses decimal units (KB through TB) and
shows up to one decimal place in the user's display culture. About includes
the repository link, the locally bundled package/licence list, and a command
opening the full notices from a bundled text file; both work offline.

When disconnected, Synchronization presents two settings cards at the same
level: **Wintodo Cloud Sync** for Univera hosting (accent **Sign in to Cloud**
action), and **Custom CalDAV server** for the user's own server (standard
**Sign in to server** action). Each names the destination and explains how to
sign in. The Cloud action opens the system browser and never asks for a
server address or password. If Cloud sign-in is unavailable, keep its card
visible as an informational row with a short availability message and no
inactive sign-in button. Show the status line only when there is a status
to report. The custom server action remains available.
Compare Settings at 640 DIP: [the window without Cloud registration](design/windows-sync-options.png)
and [the Synchronization section with Cloud sign-in enabled, in Dark theme](design/windows-cloud-sign-in.png).
**Sign in to server** on the custom card opens the credential ContentDialog.
Server and username drafts survive reopening; passwords clear
when the dialog closes. Connect is disabled until all fields are filled and
while a request runs. A failed connection keeps the dialog open with an inline
error; success dismisses it and reveals account/sync controls. When connected,
Synchronization shows two cards: the connected account card (**Wintodo Cloud
Sync** or **Custom CalDAV sync on this PC**) and **Lists to sync**. Lead with
the current sync status, how many lists are set to sync, and the sync
destination. Show the account name for a custom server; the Cloud account ID
and host are available in the disconnect confirmation. For Wintodo Cloud Sync, the last reported future access status sits in the
account card description, and sync itself verifies access against the server on
each request so renewals continue without a separate check action. While Cloud
is paused (after a missing/revoked credential or server `401`) the user can
turn a list off; selecting a new list and syncing now wait until access is
restored, and **Check Cloud access** replaces **Sync now** as the accent action
on the account card. Status and custom
account names wrap in the card description. **Sync now** is the accent action
and **Disconnect** is secondary. Primary and secondary actions stack below
640 DIP of available Settings content width and sit side by side at wider
sizes. Disconnect names the account, explains what stays on each device, and
defaults to **Keep syncing**. Single actions on other settings cards share a
152 DIP minimum width.

Offer **Delete Cloud account** on the connected Cloud card, including while
access is paused. After a verified sign-in without a connection, show the same
action on the Cloud sign-in card so the user can decline a trial and still
erase the registration. The confirmation names the account when possible,
defaults to **Cancel**, explains local retention and links to Microsoft
subscription management. Require a new sign-in to the same Cloud identity.
Keep the local connection intact if verification or deletion fails.

After connection, **Lists to sync** shows local and server lists together. Each
row identifies where its list lives, gives its open-task count, and has a
**Sync On** or **Sync Off** switch. Switching a private list on opens an
upload confirmation naming the list, account and server; **Keep on this
device** is the default. A matching name is never consent to merge lists.
During a transfer, other switches still accept choices. An accepted change
that must wait says so on its row. An indeterminate progress bar marks the
row being updated or transferred. With no enabled calendar, show **No lists
are syncing**. Cloud and custom CalDAV connections use the same list picker.

The navigation footer shows sync status only when a CalDAV account exists.
It appears after connecting and remains visible for syncing, offline and error
states until the account is disconnected. Settings → Sync is always available
to configure the first account.

---

## 13. Do not

- Do not use `ScrollViewer` around a `ListView` — it kills virtualisation.
- Do not build a custom pill/segment tab switcher; use `SelectorBar` or
  `NavigationView`.
- Do not split the window 50/50; the nav pane is fixed-width, the list flexes.
- Do not put the add-task box inside the scrolling list.
- Do not animate anything without checking `UISettings.AnimationsEnabled`.
- Do not use emoji for product or command icons. User-selected list icons are the
  sole exception; all application glyphs use Segoe Fluent Icons.
- Do not add a hamburger button at ≥ 640 px; the pane is already visible.
- Do not show a launch spinner or delay the first view. Store and other
  non-preview Release builds paint the shell first. The §1 trial allows the
  existing logo during actual loading in Debug and private DEV only.
