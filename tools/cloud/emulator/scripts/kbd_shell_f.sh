# Rows 120-122: the screen annotation tools. The annotation service is started as the Capture screen starts it;
# everything after that is tapped on its floating toolbar.
. "$HERE_LIB/scripts/kbd_shell_lib.sh"
through_intro
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow

start_tools() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell input keyevent 3; settle 2
    adb shell am start-foreground-service -n "$PKG/com.fadcam.fadrec.ui.AnnotationService"; settle 7
    shot tools_started; list_ui tools_started
    if ! has "btnTextTool"; then tap_text "btnExpandCollapse"; settle 3; shot tools_open; list_ui tools_open; fi
}
# find a control on the floating toolbar, scrolling the toolbar itself
tool() {
    local i
    for i in 0 1 2 3 4 5; do
        if has "$1"; then tap_text "$1"; settle 3; return 0; fi
        dump; xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "menuContainer" 0)
        [ -z "$xy" ] && xy="540 1200"
        set -- "$1" $xy
        swipe "$2" $(($3 + 300)) "$2" $(($3 - 300)) 500; settle 1.5
    done
    say "tool: '$1' not found"; shot tool_missing; list_ui "tool_missing_$SHOTN"
    return 1
}

# 121 project name and description
start_tools
tool "btnCurrentProject"
if [ -z "$(box_point)" ]; then tool "projectHeader"; tool "btnCurrentProject"; fi
shot row121_dialog; list_ui row121
check row121 0
check row121b 1
# 120 rename layer, then page
start_tools
tool "btnLayers"
if ! has "Layer"; then tool "annotationsHeader"; tool "btnLayers"; fi
shot layers; list_ui layers
tap_text "Rename" || tap_text "btnRename" || tap_text "btnMore" || hold_text "Layer 1"; settle 3
if [ -z "$(box_point)" ]; then shot layers2; list_ui layers2; tap_text "Rename"; settle 3; fi
check row120
start_tools
tool "btnPages"
shot pages; list_ui pages
tap_text "Rename" || hold_text "Page 1"; settle 3
if [ -z "$(box_point)" ]; then shot pages2; list_ui pages2; tap_text "Rename"; settle 3; fi
check row120b
# 122 text editor
start_tools
tool "btnTextTool"
shot text_tool; list_ui text_tool
if [ -z "$(box_point)" ]; then tap 540 800; settle 4; shot text_tool2; list_ui text_tool2; fi
check row122
finish
