// The callback bridge: dui's std::function events and timers, carried to Java.
//
// A handler is never captured across the boundary. dui stores a C++ lambda that
// captures an integer id only; the managed handler lives in a Java-side table keyed by
// that id, and a single function pointer (installed once by the Java bootstrap)
// dispatches. That is the same shape both sibling bindings use, and it has the same two
// properties: the C++ side never destroys a managed object, and the Java side never
// loses a handler it did not choose to forget.

#ifndef DUI_JAVA_EVENTS_H_
#define DUI_JAVA_EVENTS_H_

#include "common.h"
#include "guard.h"

#include <string>

namespace dui_java
{

void SetEventHandler(DuiJavaEventHandler handler);
void SetTaskHandler(DuiJavaTaskHandler handler);

/** The dui callback for a registered managed handler. Captures the id and nothing else. */
ui::EventCallback MakeEventBridge(uint64_t callbackId);

/** Run the managed task callback. Returns false when no handler is installed. */
bool InvokeTask(uint64_t taskId);

/** Resolve an event name ("click", ...) to its ui::EventType, or fail with ERR_ARG. */
ui::EventType EventTypeFromName(const std::string& name);

/** The dui name of an event type. */
std::string EventTypeName(ui::EventType type);

} // namespace dui_java

#endif // DUI_JAVA_EVENTS_H_
