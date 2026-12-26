namespace Wintodo.Sync;

/// <summary>The server did not confirm that the reserved calendar was newly created.</summary>
public sealed class CalendarPublicationNeedsReviewException(Uri calendarUrl) : Exception("Calendar creation needs review.")
{
    public Uri CalendarUrl { get; } = calendarUrl;
}
