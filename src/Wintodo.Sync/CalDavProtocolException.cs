using System.Net;
using Wintodo.Core.Models;

namespace Wintodo.Sync;

public sealed class CalDavProtocolException : Exception
{
    public CalDavProtocolException(
        string message,
        HttpStatusCode statusCode,
        string? responseBody = null)
        : base(message)
    {
        StatusCode = statusCode;
        ResponseBody = responseBody;
    }

    public HttpStatusCode StatusCode { get; }
    public CalendarWriteRejection? WriteRejection { get; init; }

    public string? ResponseBody { get; }
}
