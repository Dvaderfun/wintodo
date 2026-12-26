using System.Net;

namespace Wintodo.Import.MicrosoftTodo;

/// <summary>Localised, self-contained browser response to an OAuth redirect.</summary>
public static class SignInResponsePage
{
    public static string Build(bool failed, string title, string completeText, string failedText, string language = "en")
    {
        string heading = WebUtility.HtmlEncode(title);
        return $$"""
            <!doctype html><html lang="{{WebUtility.HtmlEncode(language)}}"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>{{heading}}</title>
            <style>
              :root { color-scheme:light dark; font:100%/1.5 system-ui,sans-serif;
                --canvas:#eff5f5; --surface:white; --ink:#142d32; --line:#cbdcda; }
              @media (prefers-color-scheme:dark) {
                :root { --canvas:#101b20; --surface:#19292e; --ink:#edf6f6; --line:#375055; }
              }
              * { box-sizing:border-box; } body { display:grid; place-items:center; min-height:100vh;
                margin:0; padding:1rem; background:var(--canvas); color:var(--ink); }
              main { width:min(100%,31rem); padding:clamp(1.25rem,6vw,2.5rem); overflow-wrap:anywhere;
                border:1px solid var(--line); border-radius:1.25rem; background:var(--surface); }
              h1 { margin:0 0 .75rem; font-size:clamp(1.5rem,6vw,2rem); line-height:1.2; } p { margin:0; }
            </style></head><body><main>
            <h1>{{heading}}</h1><p>{{WebUtility.HtmlEncode(failed ? failedText : completeText)}}</p>
            </main></body></html>
            """;
    }
}
