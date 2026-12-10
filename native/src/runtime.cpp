#include "common.h"

#include "events.h"
#include "guard.h"

#include <dui/dui.h>

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <thread>

#if defined(__APPLE__)
#include <pthread.h>
#endif

namespace dui_java
{

namespace
{

/** The window-less host for the message loop.
 *
 * OnInit/OnCleanup are empty on purpose: the Java side owns application start-up and
 * teardown, in whatever order fits the program, so dui's framework thread only supplies
 * the pump.
 */
class ManagedApp final : public ui::FrameworkThread
{
public:
    ManagedApp() : ui::FrameworkThread("duijava-ui", ui::kThreadUI) {}

    void RunLoop() { RunMessageLoop(false); }

protected:
    void OnInit() override {}
    void OnCleanup() override {}
};

ManagedApp* g_app = nullptr;
std::thread::id g_ui_thread;
bool g_ui_thread_known = false;
bool g_initialised = false;
bool g_was_shutdown = false;

/** A weak flag that never expires, for timers with no owner.
 *
 * dui reads an expired flag as "cancelled", and a default-constructed weak_ptr is
 * already expired -- so an ownerless timer handed one would vanish on its first poll.
 */
std::shared_ptr<ui::WeakFlag> g_keep_alive_flag;

thread_local std::string g_last_error;

void EnsureMessageLoopHost()
{
    // Created at startup rather than at run(), because a FrameworkThread built with
    // kThreadUI registers itself with ThreadManager in its constructor. Until that has
    // happened, PostTask(kThreadUI, ...) finds no thread and fails.
    if (g_app == nullptr)
    {
        g_app = new ManagedApp();
    }
}

std::weak_ptr<ui::WeakFlag> KeepAliveFlag()
{
    if (!g_keep_alive_flag)
    {
        g_keep_alive_flag = std::make_shared<ui::WeakFlag>();
    }
    return g_keep_alive_flag;
}

/** The weak flag that cancels a timer, and its owner key. */
std::weak_ptr<ui::WeakFlag> TimerFlag(uint64_t owner, int32_t owner_kind)
{
    if (owner == 0)
    {
        return KeepAliveFlag();
    }
    void* object = Pointer(owner);
    if (!GuardTable::Instance().AliveAs(object, owner_kind))
    {
        Fail(DUI_JAVA_ERR_DEAD, "the timer owner has been destroyed");
    }
    if (owner_kind == DUI_JAVA_KIND_WINDOW)
    {
        auto* window = static_cast<ui::WindowBase*>(object);
        return static_cast<ui::SupportWeakCallback*>(window)->GetWeakFlag();
    }
    auto* control = static_cast<ui::Control*>(object);
    return static_cast<ui::SupportWeakCallback*>(control)->GetWeakFlag();
}

} // namespace

// ---------------------------------------------------------------------------
// Error and string plumbing
// ---------------------------------------------------------------------------

std::string& LastError()
{
    return g_last_error;
}

char* DupString(const std::string& text)
{
    const std::size_t size = text.size() + 1;
    auto* buffer = static_cast<char*>(std::malloc(size));
    if (buffer == nullptr)
    {
        return nullptr;
    }
    std::memcpy(buffer, text.c_str(), size);
    return buffer;
}

void FreeString(void* memory)
{
    std::free(memory);
}

bool IsInitialised()
{
    return g_initialised;
}

void SetInitialised(bool value)
{
    g_initialised = value;
}

void RequireInitialised()
{
    if (!g_initialised)
    {
        Fail(DUI_JAVA_ERR_STATE, "dui is not initialised; call Startup() first");
    }
}

bool IsOnMainThread()
{
#if defined(__APPLE__)
    return pthread_main_np() != 0;
#else
    return true;
#endif
}

bool IsUIThread()
{
    return g_ui_thread_known && std::this_thread::get_id() == g_ui_thread;
}

void RequireUIThread()
{
    if (!g_ui_thread_known)
    {
        return; // Startup will establish it; nothing to compare against yet.
    }
    if (std::this_thread::get_id() != g_ui_thread)
    {
        Fail(DUI_JAVA_ERR_STATE,
             "dui: this call must be made on the UI thread (the one that called Run())");
    }
}

} // namespace dui_java

// ---------------------------------------------------------------------------
// Exports: diagnostics, lifetime, timers, posted tasks
// ---------------------------------------------------------------------------

using namespace dui_java;

extern "C" DUI_JAVA_API void dui_java_set_event_handler(DuiJavaEventHandler handler)
{
    SetEventHandler(handler);
}

extern "C" DUI_JAVA_API void dui_java_set_task_handler(DuiJavaTaskHandler handler)
{
    SetTaskHandler(handler);
}

extern "C" DUI_JAVA_API char* dui_java_last_error(void)
{
    return DupString(g_last_error);
}

extern "C" DUI_JAVA_API void dui_java_free(void* memory)
{
    FreeString(memory);
}

extern "C" DUI_JAVA_API char* dui_java_string_dup(const char* text)
{
    return DupString(Utf8(text));
}

extern "C" DUI_JAVA_API int32_t dui_java_startup(const char* resource_dir)
{
    return Guarded([&]() -> int32_t
    {
        if (g_was_shutdown)
        {
            Fail(DUI_JAVA_ERR_STATE,
                 "Startup() after Shutdown(); dui's global state is gone");
        }
        const std::string dir = Utf8(resource_dir);
        if (dir.empty())
        {
            Fail(DUI_JAVA_ERR_ARG, "Startup() needs an absolute resource directory");
        }
        if (!IsOnMainThread())
        {
            Fail(DUI_JAVA_ERR_STATE, "dui.startup() must be called from the main thread");
        }

        const std::thread::id current = std::this_thread::get_id();
        if (g_ui_thread_known && current != g_ui_thread)
        {
            Fail(DUI_JAVA_ERR_STATE,
                 "Startup() must be called on the thread that will call Run()");
        }
        g_ui_thread = current;
        g_ui_thread_known = true;

        EnsureMessageLoopHost();

        const bool ok = ui::GlobalManager::Instance().Startup(
            ui::LocalFilesResParam(ui::FilePath(dir)));
        if (!ok)
        {
            Fail(DUI_JAVA_ERR_STATE, "dui could not load resources from " + dir);
        }
        g_initialised = true;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_run(void)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        RequireUIThread();
        EnsureMessageLoopHost();
        g_app->RunLoop();
        delete g_app;
        g_app = nullptr;
        GuardTable::Instance().Sweep();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_quit(void)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        ui::WindowBase::PostQuitMsg(0);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_shutdown(void)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        RequireUIThread();
        // Anything the loop left behind is gone with the objects that owned it; the
        // table's entries are all expired by now.
        GuardTable::Instance().Clear();
        g_initialised = false;
        g_was_shutdown = true;
        ui::GlobalManager::Instance().Shutdown();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_is_ui_thread(int32_t* out_is_ui_thread)
{
    return Guarded([&]() -> int32_t
    {
        if (out_is_ui_thread == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_is_ui_thread is null");
        }
        *out_is_ui_thread = IsUIThread() ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API const char* dui_java_platform_string(void)
{
    // A compile-time constant, so this cannot fail and needs no Guarded() wrapper: it
    // is answerable before Startup() and after Shutdown().
    return DUI_JAVA_PLATFORM_NAME;
}

extern "C" DUI_JAVA_API int32_t dui_java_set_timer(uint64_t callback_id, uint32_t interval_ms,
                                                     int32_t repeat, uint64_t owner,
                                                     int32_t owner_kind, uint64_t* out_timer_id)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        RequireUIThread();
        if (out_timer_id == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_timer_id is null");
        }
        const std::weak_ptr<ui::WeakFlag> flag = TimerFlag(owner, owner_kind);
        const std::size_t timer_id = ui::GlobalManager::Instance().Timer().AddTimer(
            flag,
            [callback_id]()
            {
                if (!IsInitialised())
                {
                    return;
                }
                InvokeTask(callback_id);
            },
            interval_ms, repeat);
        if (timer_id == 0)
        {
            Fail(DUI_JAVA_ERR_STATE, "dui: could not create the timer");
        }
        *out_timer_id = static_cast<uint64_t>(timer_id);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_kill_timer(uint64_t timer_id)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        RequireUIThread();
        ui::GlobalManager::Instance().Timer().RemoveTimer(static_cast<std::size_t>(timer_id));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_post_to_ui(uint64_t callback_id, uint64_t* out_task_id)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        if (out_task_id == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_task_id is null");
        }
        // The task captures only the id: holding a managed object in the closure would
        // release it wherever dui discards the task, which may be a thread Java does not
        // control.
        const std::size_t task_id = ui::GlobalManager::Instance().Thread().PostTask(
            ui::kThreadUI,
            [callback_id]()
            {
                if (!IsInitialised())
                {
                    return;
                }
                InvokeTask(callback_id);
            });
        if (task_id == 0)
        {
            Fail(DUI_JAVA_ERR_STATE, "dui: failed to post the task to the UI thread");
        }
        *out_task_id = static_cast<uint64_t>(task_id);
        return DUI_JAVA_OK;
    });
}
