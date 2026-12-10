// Liveness tracking for handles handed to Java.
//
// dui owns every window and control it creates: a Box destroys its children and a
// Window deletes its root box before deleting itself. Java never owns anything, so a
// Java wrapper can outlive the object it points at -- and every method has to check,
// because dereferencing a stale handle is a use-after-free rather than a catchable error.
//
// The check is built on dui's own liveness token: SupportWeakCallback holds a
// shared_ptr<WeakFlag> and hands out weak_ptrs. When the object dies the weak_ptr
// expires. Reading an expired weak_ptr touches only the control block, never the
// object, so it stays valid after the object's storage is gone.
//
// This mirrors the guard the two sibling bindings (pydui, ruby_dui) use, with one
// addition: an object kind is recorded alongside the token, so a handle can never be
// reinterpreted as the wrong dui type.

#ifndef DUI_JAVA_GUARD_H_
#define DUI_JAVA_GUARD_H_

#include "common.h"

#include <cstddef>
#include <cstdint>
#include <mutex>
#include <type_traits>
#include <unordered_map>

namespace dui_java
{

/** Maps a dui object's address to a weak handle on its lifetime and its kind.
 *
 * The address is used only as a hash key: it is compared, never dereferenced, so an
 * entry for a freed object is harmless.
 */
class GuardTable
{
public:
    static GuardTable& Instance();

    /** Record an object's liveness token. `flag` must already be extracted: converting
     * to the virtual SupportWeakCallback base reads the object's memory, which is legal
     * only while the object is alive.
     */
    void Note(const void* object, std::weak_ptr<ui::WeakFlag> flag, int32_t kind);

    /** Whether the object recorded at this address is alive (any kind). */
    bool Alive(const void* object) const;

    /** Whether the object recorded at this address is alive and of this kind. */
    bool AliveAs(const void* object, int32_t kind) const;

    /** The kind recorded for an address, or -1 when it is not tracked. */
    int32_t KindOf(const void* object) const;

    /** Drop entries whose object is gone. Amortised inside Note(). */
    void Sweep();

    /** Drop every entry. Called at shutdown. */
    void Clear();

    std::size_t Size() const;

private:
    GuardTable() = default;

    struct Entry
    {
        std::weak_ptr<ui::WeakFlag> flag;
        int32_t kind = -1;
    };

    void SweepLocked();

    mutable std::mutex m_mutex;
    std::unordered_map<const void*, Entry> m_entries;
    std::size_t m_notes_since_sweep = 0;
};

/** The address of an object, as the handle Java receives. */
inline uint64_t MakeHandle(const void* object)
{
    return static_cast<uint64_t>(reinterpret_cast<uintptr_t>(object));
}

inline void* Pointer(uint64_t handle)
{
    return reinterpret_cast<void*>(static_cast<uintptr_t>(handle));
}

/** Install the liveness token for a freshly constructed object, if it has one.
 *
 * Must be called while the object is provably alive. Types outside dui's
 * weak-callback hierarchy are value-like (FilePath, EventArgs) and cannot go stale.
 */
template <class T>
void NoteIfTracked(T* object, int32_t kind)
{
    if constexpr (std::is_base_of_v<ui::SupportWeakCallback, T>)
    {
        auto* tracked = static_cast<ui::SupportWeakCallback*>(object);
        GuardTable::Instance().Note(static_cast<const void*>(object), tracked->GetWeakFlag(), kind);
    }
    else
    {
        (void)object;
        (void)kind;
    }
}

/** Resolve a handle to a live object of the expected kind.
 *
 * The receiver has already been unwrapped by the caller from the Java wrapper, so only
 * its address is touched -- never the storage of a destroyed object.
 */
template <class T>
T* RequireLive(uint64_t handle, int32_t kind)
{
    RequireUIThread();
    if (handle == 0)
    {
        Fail(DUI_JAVA_ERR_DEAD, "the wrapped dui object has been destroyed");
    }
    void* object = Pointer(handle);
    if (!GuardTable::Instance().AliveAs(object, kind))
    {
        Fail(DUI_JAVA_ERR_DEAD, "the wrapped dui object has been destroyed");
    }
    return static_cast<T*>(object);
}

} // namespace dui_java

#endif // DUI_JAVA_GUARD_H_
