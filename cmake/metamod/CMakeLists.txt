# Metamod-P Android stage 1. Keep the upstream submodule pristine.
find_package(Git REQUIRED)
set(upstream "${PROJECT_SOURCE_DIR}/3rdparty/metamod-p")
set(port "${CMAKE_CURRENT_BINARY_DIR}/ported")
set(patch "${CMAKE_CURRENT_SOURCE_DIR}/android-stage1.patch")
if(NOT EXISTS "${upstream}/metamod/metamod.cpp")
    message(FATAL_ERROR "Initialize 3rdparty/metamod-p with git submodule update --init")
endif()
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${patch}")
file(REMOVE_RECURSE "${port}")
file(MAKE_DIRECTORY "${port}")
file(COPY "${upstream}/metamod" "${upstream}/hlsdk" DESTINATION "${port}")
execute_process(COMMAND "${GIT_EXECUTABLE}" init -q
    WORKING_DIRECTORY "${port}" RESULT_VARIABLE init_result)
if(NOT init_result EQUAL 0)
    message(FATAL_ERROR "Could not initialize Metamod-P build staging")
endif()
execute_process(COMMAND "${GIT_EXECUTABLE}" apply --check "${patch}"
    WORKING_DIRECTORY "${port}" RESULT_VARIABLE check_result)
if(NOT check_result EQUAL 0)
    message(FATAL_ERROR "Metamod-P port does not match the pinned upstream")
endif()
execute_process(COMMAND "${GIT_EXECUTABLE}" apply "${patch}"
    WORKING_DIRECTORY "${port}" RESULT_VARIABLE apply_result)
if(NOT apply_result EQUAL 0)
    message(FATAL_ERROR "Could not apply Metamod-P Android port")
endif()
set(src
    api_hook api_info commands_meta conf_meta dllapi engine_api engineinfo
    game_support game_autodetect h_export linkgame linkplug log_meta meta_eiface
    metamod mlist mplayer mplugin mqueue mreg mutil osdep osdep_p reg_support
    sdk_util studioapi support_meta thread_logparse vdate
    osdep_linkent_linux osdep_detect_gamedll_linux xash_exports)
list(TRANSFORM src PREPEND "${port}/metamod/")
list(TRANSFORM src APPEND ".cpp")
add_library(metamod SHARED ${src})
target_include_directories(metamod PRIVATE
    "${port}/metamod" "${port}/hlsdk" "${port}/hlsdk/engine"
    "${port}/hlsdk/common" "${port}/hlsdk/dlls" "${port}/hlsdk/pm_shared")
set_target_properties(metamod PROPERTIES CXX_STANDARD 98 CXX_STANDARD_REQUIRED YES
    CXX_EXTENSIONS YES CXX_VISIBILITY_PRESET hidden)
target_compile_definitions(metamod PRIVATE __METAMOD_BUILD__ linux COMPILE_TZ="UTC"
    CS16_STAGE1_GAMEDLL="libcs${POSTFIX}.so")
target_compile_options(metamod PRIVATE -fno-exceptions -fno-rtti
    -Wno-write-strings -Wno-unknown-pragmas -Wno-attributes)
target_link_options(metamod PRIVATE -static-libstdc++ -Wl,--no-undefined -Wl,-z,max-page-size=16384)
target_link_libraries(metamod PRIVATE dl m)
set_target_postfix(metamod)
