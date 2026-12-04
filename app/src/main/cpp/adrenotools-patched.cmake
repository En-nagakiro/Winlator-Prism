# Builds adrenotools from a patched copy of the submodule in the build directory so the
# nested git submodules (adrenotools + lib/linkernsbypass) stay clean and every Android 17 /
# ARM64 BTI fix (GameNative #2520 / #2562, Ludashi #748) is tracked directly in this repository.

set(_adrenotools_src "${CMAKE_CURRENT_LIST_DIR}/adrenotools")
set(_adrenotools_dst "${CMAKE_BINARY_DIR}/adrenotools-patched")

if(NOT EXISTS "${_adrenotools_src}/lib/linkernsbypass/android_linker_ns.cpp")
    message(FATAL_ERROR "adrenotools submodule is missing: run git submodule update --init --recursive app/src/main/cpp/adrenotools")
endif()

set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS
    "${CMAKE_CURRENT_LIST_FILE}"
    "${_adrenotools_src}/lib/linkernsbypass/android_linker_ns.cpp"
    "${_adrenotools_src}/src/hook/hook_impl.cpp"
)

if(NOT EXISTS "${_adrenotools_dst}/CMakeLists.txt")
    file(COPY "${_adrenotools_src}/" DESTINATION "${_adrenotools_dst}" PATTERN ".git" EXCLUDE)
endif()

function(_adrenotools_replace_exact _var _old _new _label)
    string(FIND "${${_var}}" "${_old}" _pos)
    if(_pos EQUAL -1)
        message(FATAL_ERROR "adrenotools patch marker not found: ${_label}")
    endif()
    string(REPLACE "${_old}" "${_new}" _updated "${${_var}}")
    set(${_var} "${_updated}" PARENT_SCOPE)
endfunction()

function(_adrenotools_write_if_changed _path _content)
    if(EXISTS "${_path}")
        file(READ "${_path}" _existing)
        if(_existing STREQUAL _content)
            return()
        endif()
    endif()
    file(WRITE "${_path}" "${_content}")
endfunction()

# Patch 1: lib/linkernsbypass/android_linker_ns.cpp
# - Resolve linker symbols lazily in linkernsbypass_load_status() instead of an INIT_ARRAY constructor.
# - Bound the dlopen -> __loader_dlopen instruction walk to 32 instructions.
# - Fix mprotect() target page from &loader_dlopen (stack slot) to loader_dlopen (function address).
# - Guard indirect call with HWCAP2_BTI + ARM64 BTI/PAC landing-pad check when mprotect fails.
file(READ "${_adrenotools_src}/lib/linkernsbypass/android_linker_ns.cpp" _linker_ns_text)
string(REPLACE "\r\n" "\n" _linker_ns_text "${_linker_ns_text}")

_adrenotools_replace_exact(_linker_ns_text
    "#include <sys/mman.h>\n#include \"elf_soname_patcher.h\""
    "#include <sys/mman.h>\n#include <sys/auxv.h>\n#include \"elf_soname_patcher.h\""
    "android_linker_ns.cpp:auxv-include"
)

_adrenotools_replace_exact(_linker_ns_text
    "static bool lib_loaded;\n\n\n/* Public API */\nbool linkernsbypass_load_status() {\n    return lib_loaded;\n}"
    "static bool lib_loaded;\n\nstatic void resolve_linker_symbols();\n\n/* Public API */\nbool linkernsbypass_load_status() {\n    // Resolved on first use, not from a constructor, so loading a library that links this code never touches linker internals\n    static const bool resolved{[]() {\n        resolve_linker_symbols();\n        return true;\n    }()};\n    (void)resolved;\n    return lib_loaded;\n}"
    "android_linker_ns.cpp:lazy-init"
)

_adrenotools_replace_exact(_linker_ns_text
    "/* Private */\n__attribute__((constructor)) static void resolve_linker_symbols() {"
    "/* Private */\n#ifndef HWCAP2_BTI\n    #define HWCAP2_BTI (1 << 17)\n#endif\n\n// An indirect call can only land on BTI c, BTI jc, PACIASP or PACIBSP when the target page is BTI guarded\nstatic bool is_call_landing_pad(uint32_t instr) {\n    return instr == 0xd503245f || instr == 0xd50324df || instr == 0xd503233f || instr == 0xd503237f;\n}\n\nstatic void resolve_linker_symbols() {"
    "android_linker_ns.cpp:bti-helper"
)

_adrenotools_replace_exact(_linker_ns_text
    "        // dlopen is just a wrapper for __loader_dlopen that passes the return address as the third arg hence we can just walk it to find __loader_dlopen\n        auto blInstr{reinterpret_cast<BranchLinked *>(&dlopen)};\n        while (!blInstr->Verify())\n            blInstr++;\n\n        return reinterpret_cast<loader_dlopen_t>(blInstr + blInstr->offset);\n    }()};\n\n    // Protect the loader_dlopen function to remove the BTI attribute (since this is an internal function that isn't intended to be jumped indirectly to)\n    mprotect(align_ptr(reinterpret_cast<void *>(&loader_dlopen)), getpagesize(), PROT_WRITE | PROT_READ | PROT_EXEC);"
    "        // dlopen is just a wrapper for __loader_dlopen that passes the return address as the third arg hence we can just walk it to find __loader_dlopen\n        // Give up if the wrapper no longer looks like that\n        constexpr int MaxWrapperInstrs{32};\n        auto blInstr{reinterpret_cast<BranchLinked *>(&dlopen)};\n        for (int i{}; !blInstr->Verify(); i++, blInstr++)\n            if (i == MaxWrapperInstrs)\n                return static_cast<loader_dlopen_t>(nullptr);\n\n        return reinterpret_cast<loader_dlopen_t>(blInstr + blInstr->offset);\n    }()};\n    if (!loader_dlopen)\n        return;\n\n    // Protect the loader_dlopen function to remove the BTI attribute (since this is an internal function that isn't intended to be jumped indirectly to)\n    // It can be on a different page from dlopen\n    auto loaderDlopenPage{align_ptr(reinterpret_cast<void *>(loader_dlopen))};\n    bool btiRemoved{mprotect(loaderDlopenPage, getpagesize(), PROT_WRITE | PROT_READ | PROT_EXEC) == 0 ||\n                    mprotect(loaderDlopenPage, getpagesize(), PROT_READ | PROT_EXEC) == 0};\n\n    // If the page could not be changed, the call below is only safe when the CPU has no BTI or the target is a landing pad\n    if (!btiRemoved && (getauxval(AT_HWCAP2) & HWCAP2_BTI) &&\n        !is_call_landing_pad(*reinterpret_cast<uint32_t *>(loader_dlopen)))\n        return;"
    "android_linker_ns.cpp:dlopen-walk-and-bti-guard"
)

_adrenotools_write_if_changed("${_adrenotools_dst}/lib/linkernsbypass/android_linker_ns.cpp" "${_linker_ns_text}")

# Patch 2: src/hook/hook_impl.cpp
# - Trigger lazy linkernsbypass resolution before using linker namespace functions.
file(READ "${_adrenotools_src}/src/hook/hook_impl.cpp" _hook_impl_text)
string(REPLACE "\r\n" "\n" _hook_impl_text "${_hook_impl_text}")

_adrenotools_replace_exact(_hook_impl_text
    "    if (extinfo->library_namespace == nullptr || !(extinfo->flags & ANDROID_DLEXT_USE_NAMESPACE)) {\n        LOGI(\"hook_android_dlopen_ext: hook failed: namespace not supplied!\");\n        return fallback();\n    }\n\n    // customDriverDir will be empty"
    "    if (extinfo->library_namespace == nullptr || !(extinfo->flags & ANDROID_DLEXT_USE_NAMESPACE)) {\n        LOGI(\"hook_android_dlopen_ext: hook failed: namespace not supplied!\");\n        return fallback();\n    }\n\n    // This library has its own copy of linkernsbypass, which resolves its symbols on first use\n    if (!linkernsbypass_load_status()) {\n        LOGI(\"hook_android_dlopen_ext: hook failed: linkernsbypass failed to load!\");\n        return fallback();\n    }\n\n    // customDriverDir will be empty"
    "hook_impl.cpp:dlopen-ext-load-status"
)

_adrenotools_replace_exact(_hook_impl_text
    "__attribute__((visibility(\"default\"))) void *hook_android_load_sphal_library(const char *filename, int flags) {\n    LOGI(\"hook_android_load_sphal_library: filename: %s\", filename);\n\n    // https://android.googlesource.com/platform/system/core/+/master/libvndksupport/linker.cpp"
    "__attribute__((visibility(\"default\"))) void *hook_android_load_sphal_library(const char *filename, int flags) {\n    LOGI(\"hook_android_load_sphal_library: filename: %s\", filename);\n\n    if (!linkernsbypass_load_status())\n        return nullptr;\n\n    // https://android.googlesource.com/platform/system/core/+/master/libvndksupport/linker.cpp"
    "hook_impl.cpp:sphal-load-status"
)

_adrenotools_write_if_changed("${_adrenotools_dst}/src/hook/hook_impl.cpp" "${_hook_impl_text}")

add_subdirectory("${_adrenotools_dst}" "${CMAKE_BINARY_DIR}/adrenotools-build")
