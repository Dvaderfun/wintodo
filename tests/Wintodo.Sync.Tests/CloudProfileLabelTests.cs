using Wintodo.Core.Models;
using Wintodo.Sync.Cloud;

namespace Wintodo.Sync.Tests;

public sealed class CloudProfileLabelTests
{
    [Theory]
    [InlineData("\"  Алла Example  \"", "Алла Example")]
    [InlineData("null", null)]
    [InlineData("42", null)]
    [InlineData("\"two\\nlines\"", null)]
    [InlineData("\"bidi\\u202eoverride\"", null)]
    public void ReadsOnlySingleLineProviderText(string parameter, string? expected) =>
        Assert.Equal(expected, CloudProfileLabel.FromTokenParameter(parameter));

    [Fact]
    public void LegacyStoredCaptionDoesNotExposeTheDavLogin()
    {
        const string id = "acc_0123456789abcdef0123456789abcdef";
        var account = new Account { Username = id, DisplayName = $"Cloud account {id} on sync.example" };
        Assert.Null(CloudProfileLabel.ForSavedAccount(account));
        account.DisplayName = "Jamie Example";
        Assert.Equal("Jamie Example", CloudProfileLabel.ForSavedAccount(account));
    }
}
