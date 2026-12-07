using System.Globalization;
using System.Text;

namespace Wintodo.Core.Ical;

// Imported titles/notes can contain characters that neither iCalendar TEXT nor
// CalDAV XML can carry literally. Encode in the visible field, not a second
// copy that could overwrite another client's later edit.
internal static class IcalControlText
{
    internal const string Parameter = "X-WINTODO-CONTROLS";
    private const char Escape = '\u241b'; // Printable SYMBOL FOR ESCAPE.

    private static bool Forbidden(char c) =>
        c < ' ' && c is not ('\r' or '\n' or '\t') || c is '\u007f' or '\ufffe' or '\uffff';

    internal static void Append(StringBuilder output, string property, string text)
    {
        if (!text.Any(Forbidden))
        {
            IcalWriter.AppendLine(output, property + ":" + IcalWriter.EscapeText(text));
            return;
        }

        var encoded = new StringBuilder(text.Length);
        foreach (char ch in text)
        {
            if (Forbidden(ch)) encoded.Append(Escape).Append(((int)ch).ToString("X4", CultureInfo.InvariantCulture));
            else if (ch == Escape) encoded.Append(Escape, 2);
            else encoded.Append(ch);
        }
        IcalWriter.AppendLine(output, property + ";" + Parameter + "=1:" + IcalWriter.EscapeText(encoded.ToString()));
    }

    internal static string Read(string value, string? version)
    {
        string text = IcalReader.UnescapeText(value);
        if (version != "1" || !text.Contains(Escape)) return text;
        var result = new StringBuilder(text.Length);
        for (int i = 0; i < text.Length; i++)
        {
            char c = text[i];
            if (c == Escape && i + 1 < text.Length && text[i + 1] == Escape) i++;
            else if (c == Escape && i + 4 < text.Length &&
                ushort.TryParse(text.AsSpan(i + 1, 4), NumberStyles.AllowHexSpecifier, CultureInfo.InvariantCulture, out ushort n) &&
                Forbidden((char)n))
            {
                c = (char)n;
                i += 4;
            }
            result.Append(c);
        }
        return result.ToString();
    }
}
