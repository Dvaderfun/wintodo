using System.Text;
using System.Xml;
using Wintodo.Core.Ical;
using Wintodo.Core.Models;

namespace Wintodo.Core.Tests;

public sealed class IcalControlTextTests
{
    [Fact]
    public void ImportedControlCharactersSurviveDavAndEditsToTheVisibleNote()
    {
        var reader = new IcalReader(TimeZoneInfo.Utc);
        byte[] fixture = File.ReadAllBytes(Path.Combine(AppContext.BaseDirectory, "fixtures", "ical", "imported-note-controls.ics"));
        TodoTask task = Assert.Single(reader.Read(fixture).Tasks);
        Assert.Equal("Start\u0002end, literal ␛0002", task.Description);
        task.Description += " +\u0000\uffff\u007f\u000b\t\n";
        task.Summary += "\u0002";
        var writer = new IcalWriter(TimeZoneInfo.Utc);
        string wire = Encoding.UTF8.GetString(writer.WriteTaskRevision(new TodoList(), task, DateTimeOffset.UnixEpoch));
        Assert.Equal(wire, XmlConvert.VerifyXmlChars(wire));
        TodoTask result = Assert.Single(reader.Read(wire).Tasks);
        Assert.Equal(task.Description, result.Description);
        Assert.Equal(task.Summary, result.Summary);

        // No hidden copy can reintroduce an old control after another client removes it.
        TodoTask edited = Assert.Single(reader.Read(wire.Replace("Start␛0002end", "Edited", StringComparison.Ordinal)).Tasks);
        Assert.StartsWith("Edited, literal ␛0002", edited.Description, StringComparison.Ordinal);
        string unmarked = Encoding.UTF8.GetString(fixture).Replace(";X-WINTODO-CONTROLS=1", "", StringComparison.Ordinal);
        Assert.StartsWith("Start␛0002end", Assert.Single(reader.Read(unmarked).Tasks).Description, StringComparison.Ordinal);
    }
}
