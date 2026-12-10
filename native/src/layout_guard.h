// Liveness tracking for ui::Layout handles.
//
// Layout is the one dui object in this binding that is *not* a SupportWeakCallback, so
// the guard table cannot get a weak flag from it the way it does for windows, controls
// and bitmaps. It is also the one with mixed ownership:
//
//   * Box::Box(Window*, Layout*) takes the layout over and deletes it with the box;
//   * Box::GetLayout() lends the current layout back;
//   * Box::ResetLayout(Layout*) takes the new layout and *hands the old one back*,
//     transferring ownership of the old one to the caller;
//   * Box::FreeLayout(Layout*) deletes a layout that is not currently installed.
//
// So a layout handle can be alive for two different reasons -- detached and owned by
// the shim, or installed in a live Box -- and the same guard table entry answers both:
//
//   * detached layouts are noted with a keep-alive WeakFlag that this registry holds,
//     so they stay live until Box::FreeLayout / dui_java_layout_free marks them freed
//     (which drops the flag and therefore expires the entry);
//   * installed layouts are noted with the owning Box's own weak flag, so they expire
//     exactly when the Box deletes them in its destructor.
//
// Nothing here ever dereferences a handle in order to decide whether it is alive: the
// table lookup and the weak_ptr check are the only reads, which is what makes a stale
// handle report DUI_JAVA_ERR_DEAD instead of faulting.

#ifndef DUI_JAVA_LAYOUT_GUARD_H_
#define DUI_JAVA_LAYOUT_GUARD_H_

#include "common.h"
#include "guard.h"

#include <dui/dui.h>

#include <memory>
#include <mutex>
#include <unordered_map>

namespace dui_java
{

class LayoutRegistry
{
public:
    static LayoutRegistry& Instance();

    /** Note a layout the shim owns: keep-alive flag lives here until freed. */
    void NoteDetached(ui::Layout* layout);

    /** Note a layout installed in a live box: it expires with the box. */
    void NoteOwnedBy(ui::Layout* layout, ui::Box* owner);

    /** Drop the keep-alive flag of a layout that has just been deleted.
     *
     * A duplicate call is harmless: deleting the same pointer twice is the caller's bug,
     * but the registry must not turn it into a second free of the flag. */
    void MarkFreed(ui::Layout* layout);

    /** Drop all state (shutdown). */
    void Clear();

private:
    LayoutRegistry() = default;

    std::mutex m_mutex;
    std::unordered_map<const void*, std::shared_ptr<ui::WeakFlag>> m_keep_alive;
};

/** Resolve a layout handle to a live ui::Layout, or fail with ERR_DEAD.
 *
 * Checked against the guard table only: see the header comment for why that is enough
 * for both the detached and the installed case.
 */
ui::Layout* RequireLiveLayout(uint64_t handle);

} // namespace dui_java

#endif // DUI_JAVA_LAYOUT_GUARD_H_
