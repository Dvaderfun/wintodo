using Wintodo.Core.Models;

namespace Wintodo.Core.Ical;

public sealed class IcalCalendar
{
    public string? Name { get; set; }

    public ListColor? Color { get; set; }

    public string? IconEmoji { get; set; }

    // A VEVENT (or other primary component) belongs to another calendar client.
    // VTIMEZONE is metadata which may accompany an ordinary task.
    public bool HasNonTaskComponent { get; internal set; }

    public List<TodoTask> Tasks { get; } = [];
}
