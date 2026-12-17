using System.Globalization;
using System.Text;
using System.Text.Json;
using Wintodo.Core.Ical;
using Wintodo.Core.Models;

namespace Wintodo.Core.Tests;

public sealed class ClientContractTests
{
    [Fact]
    public void MobileWeeklyCompletion_ReadsAndRewritesTheSameMasterAndDisplayAlarm()
    {
        // TaskCalendarTest reproduces these exact lines by completing the previous occurrence in mobile SQLite.
        string fixture = Path.Combine(AppContext.BaseDirectory, "fixtures", "ical", "mobile-recurring-reminder.ics");
        var reader = new IcalReader(TimeZoneInfo.Utc);
        IcalCalendar calendar = reader.Read(File.ReadAllBytes(fixture));
        byte[] output = new IcalWriter(TimeZoneInfo.Utc).WriteCalendar(calendar, DateTimeOffset.UnixEpoch);
        TodoTask task = Assert.Single(reader.Read(output).Tasks);
        Assert.Equal("filter-task", task.Uid);
        Assert.Equal("FREQ=WEEKLY", task.RRule);
        Assert.True(task.DueIsDateOnly);
        Assert.Equal("2026-12-08", task.Due?.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture));
        TaskAlarm alarm = Assert.Single(task.Alarms);
        Assert.Equal("filter-alarm", alarm.Uid);
        Assert.Equal(AlarmAction.Display, alarm.Action);
        Assert.Equal(new DateTimeOffset(2026, 12, 7, 9, 0, 0, TimeSpan.Zero), alarm.Trigger);
        Assert.Equal("Bring a fresh cartridge", alarm.Description);
        string wire = Encoding.UTF8.GetString(output).ReplaceLineEndings("\n");
        Assert.Contains("X-TEST-TASK:keep\n", wire, StringComparison.Ordinal);
        Assert.Contains("X-TEST-ALARM;X-LABEL=\"one:two\":vendor-\n value\nEND:VALARM", wire, StringComparison.Ordinal);
    }

    [Fact]
    public void RenameWithStep_PreservesTaskIdentityDateAndVendorProperty()
    {
        string root = AppContext.BaseDirectory;
        using JsonDocument example = JsonDocument.Parse(
            File.ReadAllBytes(Path.Combine(root, "contracts", "cases", "rename-with-step.json")));
        JsonElement scenario = example.RootElement;
        JsonElement rename = scenario.GetProperty("rename");
        JsonElement expected = scenario.GetProperty("expected");
        string uid = rename.GetProperty("uid").GetString()!;
        string summary = rename.GetProperty("summary").GetString()!;
        string stepUid = expected.GetProperty("stepUid").GetString()!;

        var reader = new IcalReader(TimeZoneInfo.Utc);
        byte[] source = File.ReadAllBytes(Path.Combine(root, "fixtures", scenario.GetProperty("fixture").GetString()!));
        IcalCalendar calendar = reader.Read(source);
        TodoTask parent = Assert.Single(calendar.Tasks, task => task.Uid == uid);
        Assert.NotEqual(summary, parent.Summary);
        parent.Summary = summary;
        byte[] exported = new IcalWriter(TimeZoneInfo.Utc).WriteCalendar(calendar, DateTimeOffset.UnixEpoch);

        var tasks = reader.Read(exported).Tasks.ToDictionary(task => task.Uid, StringComparer.Ordinal);
        Assert.Equal(new[] { uid, stepUid }.Order(StringComparer.Ordinal), tasks.Keys.Order(StringComparer.Ordinal));
        Assert.Equal(summary, tasks[uid].Summary);
        Assert.Equal(uid, tasks[stepUid].ParentUid);
        Assert.True(tasks[uid].DueIsDateOnly);
        Assert.Equal(expected.GetProperty("allDayDue").GetString(),
            tasks[uid].Due?.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture));

        JsonElement property = expected.GetProperty("parentProperty");
        string name = property.GetProperty("name").GetString()!;
        string value = property.GetProperty("value").GetString()!;
        string[] blocks = Encoding.UTF8.GetString(exported).Split("END:VTODO\r\n", StringSplitOptions.None);
        string parentBlock = Assert.Single(blocks, block => block.Contains($"\r\nUID:{uid}\r\n", StringComparison.Ordinal));
        // Unknown lines retain their original terminator, even amid canonical CRLF output.
        string propertyLine = $"{name}:{value}";
        string raw = Assert.Single(Encoding.UTF8.GetString(source).Split('\n'),
            line => line == propertyLine || line == propertyLine + "\r");
        Assert.Contains($"\n{raw}\n", parentBlock, StringComparison.Ordinal);
    }
}
