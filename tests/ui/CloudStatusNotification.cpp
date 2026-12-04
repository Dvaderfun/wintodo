// A UIA client for the synthetic WintodoTest window; it never sends input.
#include <windows.h>
#include <UIAutomation.h>
#include <wrl.h>
#include <cstdio>
#include <cwchar>

using namespace Microsoft::WRL;

class CancellationNotification final : public RuntimeClass<RuntimeClassFlags<ClassicCom>, IUIAutomationNotificationEventHandler> {
public:
    CancellationNotification() : matched(CreateEventW(nullptr, TRUE, FALSE, nullptr)) {}
    ~CancellationNotification() { if (matched) CloseHandle(matched); }
    HANDLE matched;

    HRESULT STDMETHODCALLTYPE HandleNotificationEvent(IUIAutomationElement*, NotificationKind kind,
            NotificationProcessing processing, BSTR text, BSTR activity) override {
        if (kind == NotificationKind_Other && processing == NotificationProcessing_MostRecent &&
                activity && wcscmp(activity, L"Wintodo.CloudStatus") == 0 &&
                text && wcscmp(text, L"Cloud sign-in was cancelled.") == 0) {
            SetEvent(matched);
        }
        return S_OK;
    }
};

static int Observe(HWND window) {
    ComPtr<IUIAutomation5> automation;
    ComPtr<IUIAutomationElement> root;
    auto handler = Make<CancellationNotification>();
    if (!handler || !handler->matched ||
        FAILED(CoCreateInstance(__uuidof(CUIAutomation8), nullptr, CLSCTX_INPROC_SERVER, IID_PPV_ARGS(&automation))) ||
        FAILED(automation->ElementFromHandle(window, &root)) ||
        FAILED(automation->AddNotificationEventHandler(root.Get(), TreeScope_Subtree, nullptr, handler.Get()))) return 2;
    // The gate waits for subscription, and only then invokes Cancel in the app.
    puts("READY");
    fflush(stdout);
    DWORD result = WaitForSingleObject(handler->matched, 30000);
    if (FAILED(automation->RemoveNotificationEventHandler(root.Get(), handler.Get()))) return 3;
    return result == WAIT_OBJECT_0 ? 0 : 4;
}

int wmain(int argc, wchar_t** argv) {
    if (argc != 2) return 1;
    wchar_t* end = nullptr;
    auto id = wcstoull(argv[1], &end, 10);
    HWND window = reinterpret_cast<HWND>(id);
    if (!id || *end || !IsWindow(window) || FAILED(CoInitializeEx(nullptr, COINIT_MULTITHREADED))) return 1;
    int result = Observe(window);
    CoUninitialize();
    return result;
}
