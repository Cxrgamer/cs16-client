# Pinned Metamod-R-derived FWGS port; stage sources in the build directory.
find_package(Git REQUIRED)
set(upstream "${PROJECT_SOURCE_DIR}/3rdparty/metamod-r-fwgs")
set(port "${CMAKE_CURRENT_BINARY_DIR}/ported")
set(patch "${CMAKE_CURRENT_SOURCE_DIR}/android-stage1.patch")
if(NOT EXISTS "${upstream}/metamod/src/metamod.cpp" OR
   NOT EXISTS "${upstream}/library-suffix/src/library_suffix.c")
    message(FATAL_ERROR "Initialize 3rdparty/metamod-r-fwgs recursively")
endif()
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${patch}")
file(REMOVE_RECURSE "${port}")
file(MAKE_DIRECTORY "${port}")
file(COPY "${upstream}/metamod" "${upstream}/public" DESTINATION "${port}")
execute_process(COMMAND "${GIT_EXECUTABLE}" init -q WORKING_DIRECTORY "${port}" RESULT_VARIABLE rc)
if(NOT rc EQUAL 0)
    message(FATAL_ERROR "Cannot initialize Metamod-R build staging")
endif()
execute_process(COMMAND "${GIT_EXECUTABLE}" apply --check "${patch}" WORKING_DIRECTORY "${port}" RESULT_VARIABLE rc)
if(NOT rc EQUAL 0)
    message(FATAL_ERROR "Metamod-R Android patch does not match pinned sources")
endif()
execute_process(COMMAND "${GIT_EXECUTABLE}" apply "${patch}" WORKING_DIRECTORY "${port}" RESULT_VARIABLE rc)
if(NOT rc EQUAL 0)
    message(FATAL_ERROR "Cannot apply Metamod-R Android patch")
endif()
if(BUILD_AMXX110_STAGE2)
    set(amxx_patch "${CMAKE_CURRENT_SOURCE_DIR}/android-amxx-stage2.patch")
    set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${amxx_patch}")
    execute_process(COMMAND "${GIT_EXECUTABLE}" apply "${amxx_patch}" WORKING_DIRECTORY "${port}" RESULT_VARIABLE rc)
    if(NOT rc EQUAL 0)
        message(FATAL_ERROR "Cannot apply AMXX stage 2 integration")
    endif()
endif()
# The parent is cs16-client, not Metamod's CMake root. Use its own version script with explicit source path.
execute_process(COMMAND "${CMAKE_COMMAND}" "-DAPP_SOURCE_DIR=${upstream}"
    "-DAPP_BINARY_DIR=${CMAKE_CURRENT_BINARY_DIR}"
    -P "${upstream}/cmake/AppVersion.cmake" RESULT_VARIABLE rc)
if(NOT rc EQUAL 0)
    message(FATAL_ERROR "Cannot generate Metamod-R version")
endif()
set(src api_info commands_meta conf_meta dllapi engine_api game_support h_export
    log_meta mdebug meta_rehlds_api metamod mextdll mlist mplayer mplugin
    mreg mutil precompiled public_amalgamation physint_dllapi reg_support
    sdk_util studioapi sys_module utils)
list(TRANSFORM src PREPEND "${port}/metamod/src/")
list(TRANSFORM src APPEND ".cpp")
add_library(metamod SHARED ${src} "${upstream}/library-suffix/src/library_suffix.c")
set_target_properties(metamod PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED YES
    CXX_EXTENSIONS YES)
target_include_directories(metamod PRIVATE
    "${CMAKE_CURRENT_BINARY_DIR}" "${port}/metamod" "${port}/metamod/src"
    "${port}/metamod/include/engine" "${port}/metamod/include/common"
    "${port}/metamod/include/dlls" "${port}/metamod/include/game_shared"
    "${port}/metamod/include/pm_shared" "${port}/metamod/include/public"
    "${port}/public" "${upstream}/library-suffix/include")
target_compile_definitions(metamod PRIVATE METAMOD_CORE BUILD_STATIC_LIBSTDC
    _LINUX LINUX linux _stricmp=strcasecmp _strnicmp=strncasecmp
    _strdup=strdup _unlink=unlink _write=write _close=close _getcwd=getcwd
    _vsnprintf=vsnprintf _vsnwprintf=vswprintf _snprintf=snprintf
    CS16_STAGE1_GAMEDLL="libcs${POSTFIX}.so")
target_compile_options(metamod PRIVATE -fno-exceptions -fno-builtin)
target_link_options(metamod PRIVATE -static-libstdc++ -Wl,--no-undefined -Wl,-z,max-page-size=16384)
target_link_libraries(metamod PRIVATE dl m)
set_target_postfix(metamod)

if(BUILD_AMXX110_STAGE2)
    target_compile_definitions(metamod PRIVATE CS16_STAGE2_AMXX="libamxmodx${POSTFIX}.so")
endif()
