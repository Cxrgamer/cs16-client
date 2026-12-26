# AMXX 1.10, vendored by pinned submodule. Local port is applied only to build staging.
find_package(Git REQUIRED)
set(upstream "${PROJECT_SOURCE_DIR}/3rdparty/amxmodx")
set(mm "${CMAKE_CURRENT_BINARY_DIR}/../metamod-r/ported/metamod")
if(NOT EXISTS "${mm}/src/meta_api.h")
    set(mm "${PROJECT_SOURCE_DIR}/3rdparty/metamod-r-fwgs/metamod")
endif()
set(port "${CMAKE_CURRENT_BINARY_DIR}/ported")
set(patch "${CMAKE_CURRENT_SOURCE_DIR}/android-stage2.patch")
if(NOT EXISTS "${upstream}/public/amtl/amtl/am-vector.h")
    message(FATAL_ERROR "Initialize 3rdparty/amxmodx recursively")
endif()
set(module_patch "${CMAKE_CURRENT_SOURCE_DIR}/android-modules.patch")
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${patch}" "${module_patch}")
file(REMOVE_RECURSE "${port}")
file(MAKE_DIRECTORY "${port}")
file(COPY "${upstream}/amxmodx" "${upstream}/public" "${upstream}/third_party" DESTINATION "${port}" PATTERN ".git" EXCLUDE)
file(COPY "${upstream}/modules/fun" "${upstream}/modules/nvault"
    "${upstream}/modules/engine" "${upstream}/modules/cstrike" "${upstream}/modules/fakemeta"
    "${upstream}/modules/hamsandwich" DESTINATION "${port}/modules")
execute_process(COMMAND "${GIT_EXECUTABLE}" init -q WORKING_DIRECTORY "${port}" RESULT_VARIABLE rc)
if(NOT rc EQUAL 0)
    message(FATAL_ERROR "Cannot stage AMXX")
endif()
execute_process(COMMAND "${GIT_EXECUTABLE}" apply "${patch}" WORKING_DIRECTORY "${port}" RESULT_VARIABLE rc)
if(NOT rc EQUAL 0)
    message(FATAL_ERROR "AMXX patch does not match pinned sources")
endif()
execute_process(COMMAND "${GIT_EXECUTABLE}" apply "${module_patch}" WORKING_DIRECTORY "${port}" RESULT_VARIABLE rc)
if(NOT rc EQUAL 0)
    message(FATAL_ERROR "AMXX module patch does not match staged sources")
endif()
# Bionic strerror_r returns int at API 21 (unlike glibc GNU variant).
set(amtl_errors "${port}/public/amtl/amtl/os/am-system-errors.h")
file(READ "${amtl_errors}" amtl_text)
string(REPLACE "#elif defined(KE_LINUX)" "#elif defined(KE_LINUX) && !defined(__ANDROID__)" amtl_text "${amtl_text}")
file(WRITE "${amtl_errors}" "${amtl_text}")
include(sources.cmake)
list(TRANSFORM amxx_sources PREPEND "${port}/")
add_library(amxmodx SHARED ${amxx_sources})
set_target_properties(amxmodx PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED YES)
target_include_directories(amxmodx PRIVATE
    "${port}/amxmodx" "${port}/public" "${port}/public/sdk" "${port}/public/amtl"
    "${port}/public/amtl/amtl" "${port}/public/memtools" "${port}/public/resdk"
    "${port}/third_party" "${port}/third_party/hashing" "${port}/third_party/utf8rewind"
    "${mm}/src" "${mm}/include/engine" "${mm}/include/common"
    "${mm}/include/dlls" "${mm}/include/game_shared" "${mm}/include/pm_shared" "${mm}/include/public"
    "${PROJECT_SOURCE_DIR}/3rdparty/metamod-r-fwgs/public"
)
target_compile_definitions(amxmodx PRIVATE _LINUX LINUX POSIX HAVE_STDINT_H HAVE_I64
    AMX_NOPROPLIST PAWN_CELL_SIZE=32 CS16_PORTABLE_VM AMXAPI=
    stricmp=strcasecmp strnicmp=strncasecmp _snprintf=snprintf _vsnprintf=vsnprintf __BYTE_ORDER=__ORDER_LITTLE_ENDIAN__)
target_compile_options(amxmodx PRIVATE -fsigned-char -fno-strict-aliasing
    -Wno-narrowing -Wno-invalid-offsetof -Wno-register -Wno-deprecated-register -fvisibility=hidden)
target_link_options(amxmodx PRIVATE -Wl,--no-undefined -Wl,-z,max-page-size=16384)
target_link_libraries(amxmodx PRIVATE dl m z)
set_target_postfix(amxmodx)

# Only audited native modules are included; desktop libraries are never loaded.
target_compile_definitions(amxmodx PRIVATE CS16_MODULE_SUFFIX="${POSTFIX}.so")
function(add_amxx_module name)
    add_library(amxx_${name} SHARED "${port}/public/sdk/amxxmodule.cpp" ${ARGN})
    set_target_properties(amxx_${name} PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED YES)
    get_target_property(core_includes amxmodx INCLUDE_DIRECTORIES)
    target_include_directories(amxx_${name} PRIVATE "${port}/modules/${name}" ${core_includes})
    get_target_property(core_defines amxmodx COMPILE_DEFINITIONS)
    target_compile_definitions(amxx_${name} PRIVATE ${core_defines})
    get_target_property(core_options amxmodx COMPILE_OPTIONS)
    target_compile_options(amxx_${name} PRIVATE ${core_options})
    target_link_options(amxx_${name} PRIVATE -Wl,--no-undefined -Wl,-z,max-page-size=16384)
    target_link_libraries(amxx_${name} PRIVATE dl m)
    set_target_postfix(amxx_${name})
endfunction()
add_amxx_module(fun "${port}/modules/fun/fun.cpp" "${port}/public/memtools/MemoryUtils.cpp")
add_amxx_module(nvault "${port}/modules/nvault/amxxapi.cpp" "${port}/modules/nvault/Binary.cpp"
    "${port}/modules/nvault/Journal.cpp" "${port}/modules/nvault/NVault.cpp")
# Upstream also builds CDetour (x86 code patching); this port hooks LightStyle through Metamod.
add_amxx_module(engine "${port}/modules/engine/amxxapi.cpp" "${port}/modules/engine/engine.cpp"
    "${port}/modules/engine/entity.cpp" "${port}/modules/engine/forwards.cpp" "${port}/modules/engine/globals.cpp")

# Field offsets are taken from the game classes of this very build: these object
# files borrow ReGameDLL's include paths, definitions and flags.
function(add_game_offsets name dir source)
    add_library(${name} OBJECT "${CMAKE_CURRENT_SOURCE_DIR}/${dir}/${source}")
    foreach(property INCLUDE_DIRECTORIES COMPILE_DEFINITIONS COMPILE_FLAGS)
        get_target_property(value regamedll ${property})
        set_property(TARGET ${name} PROPERTY ${property} "${value}")
    endforeach()
    target_include_directories(${name} PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/${dir}")
    set_target_properties(${name} PROPERTIES CXX_STANDARD 14 CXX_STANDARD_REQUIRED YES
        POSITION_INDEPENDENT_CODE ON)
    add_dependencies(${name} appversion)
endfunction()
add_game_offsets(cs16_offsets cstrike cs16_offsets.cpp)
add_game_offsets(cs16_pdata fakemeta pdata_map.cpp)

# Upstream also builds CDetour and MemoryUtils for non-ReGameDLL servers.
set(cs "${port}/modules/cstrike/cstrike")
add_amxx_module(cstrike "${cs}/CstrikeMain.cpp" "${cs}/CstrikePlayer.cpp" "${cs}/CstrikeNatives.cpp"
    "${cs}/CstrikeHacks.cpp" "${cs}/CstrikeUtils.cpp" "${cs}/CstrikeUserMessages.cpp"
    "${cs}/CstrikeItemsInfos.cpp" "${port}/public/resdk/mod_regamedll_api.cpp"
    $<TARGET_OBJECTS:cs16_offsets>)
target_include_directories(amxx_cstrike PRIVATE "${cs}" "${CMAKE_CURRENT_SOURCE_DIR}/cstrike")

# CSX (statistics) only uses the engine API and user messages.
set(csx "${port}/modules/cstrike/csx")
add_amxx_module(csx "${csx}/CMisc.cpp" "${csx}/CRank.cpp" "${csx}/meta_api.cpp"
    "${csx}/rank.cpp" "${csx}/usermsg.cpp")
target_include_directories(amxx_csx PRIVATE "${csx}")

set(fm "${port}/modules/fakemeta")
add_amxx_module(fakemeta "${fm}/fakemeta_amxx.cpp" "${fm}/dllfunc.cpp" "${fm}/engfunc.cpp"
    "${fm}/pdata.cpp" "${fm}/pdata_entities.cpp" "${fm}/pdata_gamerules.cpp" "${fm}/forward.cpp"
    "${fm}/fm_tr.cpp" "${fm}/fm_tr2.cpp" "${fm}/pev.cpp" "${fm}/glb.cpp" "${fm}/misc.cpp"
    "${port}/public/resdk/mod_regamedll_api.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/fakemeta/fm_share.cpp"
    $<TARGET_OBJECTS:cs16_pdata>)
target_include_directories(amxx_fakemeta PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/fakemeta")

# Ham Sandwich: upstream patches vtables with generated x86 trampolines. This port
# (hamsandwich/) puts typed functions, built against ReGameDLL, in the vtable slots.
set(ham "${CMAKE_CURRENT_BINARY_DIR}/ham")
file(COPY "${upstream}/modules/hamsandwich/ham_const.h" DESTINATION "${ham}")
# Function names, in enum order, come from the upstream table.
file(STRINGS "${upstream}/modules/hamsandwich/hook_native.cpp" ham_lines REGEX "{ V(_REMOVED)?\\(")
set(ham_names "")
foreach(line IN LISTS ham_lines)
    string(REGEX REPLACE "^.*{ V(_REMOVED)?\\([ \t]*\"([^\"]*)\".*$" "\\2" ham_name "${line}")
    string(APPEND ham_names "\"${ham_name}\",\n")
endforeach()
file(WRITE "${ham}/ham_names.inc" "${ham_names}")
add_game_offsets(cs16_ham hamsandwich ham_game.cpp)
target_include_directories(cs16_ham PRIVATE "${ham}")
add_amxx_module(hamsandwich "${CMAKE_CURRENT_SOURCE_DIR}/hamsandwich/ham_module.cpp"
    $<TARGET_OBJECTS:cs16_ham> $<TARGET_OBJECTS:cs16_pdata>)
target_include_directories(amxx_hamsandwich PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/hamsandwich"
    "${CMAKE_CURRENT_SOURCE_DIR}/fakemeta" "${ham}")
