#include "events.h"

#include <cstring>

namespace dui_java
{

namespace
{

DuiJavaEventHandler g_event_handler = nullptr;
DuiJavaTaskHandler g_task_handler = nullptr;

/** Project ui::EventArgs into the ABI struct.
 *
 * The sender is noted only when it is provably alive: IsSenderExpired() answers that
 * from the weak flag, and an expired sender is reported as a null handle rather than a
 * dead pointer the Java side might wrap and later dereference.
 */
void FillEventArgs(const ui::EventArgs& args, DuiJavaEventArgs* out, bool* sender_is_control)
{
    std::memset(out, 0, sizeof(*out));
    out->event_type = static_cast<int32_t>(args.eventType);
    out->event_data = args.eventData;
    out->list_ctrl_type = args.listCtrlType;
    out->vk_code = static_cast<int32_t>(args.vkCode);
    out->pt_x = args.ptMouse.x;
    out->pt_y = args.ptMouse.y;
    out->modifier_key = args.modifierKey;
    out->w_param = static_cast<uint64_t>(args.wParam);
    out->l_param = static_cast<uint64_t>(static_cast<int64_t>(args.lParam));
    out->event_data_ptr = static_cast<uint64_t>(reinterpret_cast<uintptr_t>(args.pEventData));
    out->extra_data_ptr = static_cast<uint64_t>(reinterpret_cast<uintptr_t>(args.pExtraData));

    *sender_is_control = false;
    if (args.IsSenderExpired())
    {
        out->sender_expired = 1;
        return;
    }
    ui::Control* sender = args.GetSender();
    if (sender != nullptr)
    {
        // The sender is alive (checked above), so noting it here is legal; it may be a
        // control the Java side has not seen yet, in which case this is what makes it
        // wrappable.
        NoteIfTracked(sender, DUI_JAVA_KIND_CONTROL);
        out->sender = MakeHandle(sender);
        *sender_is_control = true;
    }
}

} // namespace

void SetEventHandler(DuiJavaEventHandler handler)
{
    g_event_handler = handler;
}

void SetTaskHandler(DuiJavaTaskHandler handler)
{
    g_task_handler = handler;
}

ui::EventCallback MakeEventBridge(uint64_t callbackId)
{
    return [callbackId](const ui::EventArgs& args) -> bool
    {
        DuiJavaEventHandler handler = g_event_handler;
        if (handler == nullptr)
        {
            return false;
        }
        DuiJavaEventArgs native_args;
        bool sender_is_control = false;
        FillEventArgs(args, &native_args, &sender_is_control);
        return handler(callbackId, &native_args) != 0;
    };
}

bool InvokeTask(uint64_t taskId)
{
    DuiJavaTaskHandler handler = g_task_handler;
    if (handler == nullptr)
    {
        return false;
    }
    return handler(taskId) != 0;
}

ui::EventType EventTypeFromName(const std::string& name)
{
    const ui::EventType type = ui::EventUtils::StringToEventType(name);
    if (type == ui::kEventNone)
    {
        Fail(DUI_JAVA_ERR_ARG, "unknown dui event name: " + name);
    }
    return type;
}

std::string EventTypeName(ui::EventType type)
{
    return ui::EventUtils::EventTypeToString(type);
}

} // namespace dui_java
