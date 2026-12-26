namespace Wintodo.Core.Models;

/// <summary>A reserved destination and independent identifier for recovering an uncertain calendar creation.</summary>
public sealed record CalendarPublication(string RemoteUrl, string Proof);
