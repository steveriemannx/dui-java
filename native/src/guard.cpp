#include "guard.h"

#include <algorithm>
#include <vector>

namespace dui_java
{

GuardTable& GuardTable::Instance()
{
    static GuardTable table;
    return table;
}

void GuardTable::Note(const void* object, std::weak_ptr<ui::WeakFlag> flag, int32_t kind)
{
    if (object == nullptr)
    {
        return;
    }
    std::lock_guard<std::mutex> lock(m_mutex);
    m_entries[object] = Entry{std::move(flag), kind};
    // Keep the table proportional to live objects rather than to objects ever created.
    if (++m_notes_since_sweep >= 256)
    {
        SweepLocked();
    }
}

bool GuardTable::Alive(const void* object) const
{
    if (object == nullptr)
    {
        return false;
    }
    std::lock_guard<std::mutex> lock(m_mutex);
    auto found = m_entries.find(object);
    if (found == m_entries.end())
    {
        return false;
    }
    return !found->second.flag.expired();
}

bool GuardTable::AliveAs(const void* object, int32_t kind) const
{
    if (object == nullptr)
    {
        return false;
    }
    std::lock_guard<std::mutex> lock(m_mutex);
    auto found = m_entries.find(object);
    if (found == m_entries.end())
    {
        return false;
    }
    if (kind >= 0 && found->second.kind != kind)
    {
        return false;
    }
    return !found->second.flag.expired();
}

int32_t GuardTable::KindOf(const void* object) const
{
    if (object == nullptr)
    {
        return -1;
    }
    std::lock_guard<std::mutex> lock(m_mutex);
    auto found = m_entries.find(object);
    return found == m_entries.end() ? -1 : found->second.kind;
}

void GuardTable::Sweep()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    SweepLocked();
}

void GuardTable::SweepLocked()
{
    m_notes_since_sweep = 0;
    for (auto it = m_entries.begin(); it != m_entries.end();)
    {
        if (it->second.flag.expired())
        {
            it = m_entries.erase(it);
        }
        else
        {
            ++it;
        }
    }
}

void GuardTable::Clear()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    m_entries.clear();
    m_notes_since_sweep = 0;
}

std::size_t GuardTable::Size() const
{
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_entries.size();
}

} // namespace dui_java
