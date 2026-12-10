// Small shared pieces of the native shim: error handling, string marshalling, and the
// process-wide lifecycle state every entry point checks.

#ifndef DUI_JAVA_COMMON_H_
#define DUI_JAVA_COMMON_H_

#include "dui_java/abi.h"

#include <dui/dui.h>

#include <cstdint>
#include <cstdlib>
#include <memory>
#include <stdexcept>
#include <string>

namespace dui_java
{

/** An error that carries the ABI status code it should be reported as. */
class JavaError final : public std::runtime_error
{
public:
    JavaError(int32_t code, const std::string& message)
        : std::runtime_error(message), m_code(code)
    {
    }

    int32_t Code() const noexcept { return m_code; }

private:
    int32_t m_code;
};

inline void Fail(int32_t code, const std::string& message)
{
    throw JavaError(code, message);
}

/** The calling thread's last error message, read back by the Java side to build an exception. */
std::string& LastError();

/** Run one shim body, translating every exception into a status code.
 *
 * The body returns a DuiJavaStatus. Nothing is allowed to escape into Java as a C++
 * exception: an unwind through Java frames is undefined behaviour.
 */
template <class Body>
int32_t Guarded(Body&& body)
{
    try
    {
        return body();
    }
    catch (const JavaError& error)
    {
        LastError() = error.what();
        return error.Code();
    }
    catch (const std::exception& error)
    {
        LastError() = error.what();
        return DUI_JAVA_ERR_NATIVE;
    }
    catch (...)
    {
        LastError() = "unhandled C++ exception in the DuiJava shim";
        return DUI_JAVA_ERR_NATIVE;
    }
}

/** A UTF-8 argument, tolerating a null pointer by treating it as empty. */
inline std::string Utf8(const char* text)
{
    return text != nullptr ? std::string(text) : std::string();
}

/** Copy a string into shim-owned memory for a `char**` out-parameter.
 *
 * Allocated with malloc, released through dui_java_free: the CRT the shim links is not
 * necessarily the one the JVM holds, and java.lang.foreign has no free of its own, so
 * the Java side always comes back through this library to free.
 */
char* DupString(const std::string& text);

/** Free a string from any `char**` out-parameter. Null-tolerant. */
void FreeString(void* memory);

/** Lifecycle state, maintained by runtime.cpp. */
bool IsInitialised();
void SetInitialised(bool value);
void RequireInitialised();

/** Whether this call is on the thread that will run the message loop.
 *
 * On macOS the check is the process's main thread, because AppKit only tolerates window
 * and application calls from it -- and dui's backend reacts to an off-main-thread call
 * with dispatch_sync, which deadlocks rather than failing.
 */
bool IsOnMainThread();

/** Whether the calling thread is the UI thread dui recorded at startup. */
bool IsUIThread();

/** Fail with ERR_STATE unless the caller is on the UI thread.
 *
 * dui asserts the UI thread in dozens of places, and on macOS a violation surfaces as a
 * deadlock rather than an error -- so every entry point that touches window or control
 * state checks first.
 */
void RequireUIThread();

} // namespace dui_java

#endif // DUI_JAVA_COMMON_H_
