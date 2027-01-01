"""OWN-ICONS: our own drawings for the picture names that still held FadCam's first import.

Same hand as the rooms' icons (ICON-1, ICON-b): solid, soft-cornered, parts told apart by a cut instead of an
outline, no stroke under 1.6 units on the 24-unit grid. Nothing here was traced from the old pictures or taken
from an icon set. Marks (P solid, S stroke, C circle, R rounded box, G moved group) come from icons-sound-setup/draw.py.
"""
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'icons-sound-setup'))
from draw import C, G, P, R, S, sparkle  # noqa: E402

GAP = 1.6


def flip(b):
    return G(b, 'translate(24 0) scale(-1 1)')


def turn(b, a, x=12, y=12):
    return G(b, 'rotate(%g %g %g)' % (a, x, y))


def at(b, x, y, k=1):
    return G(b, 'translate(%g %g) scale(%g)' % (x, y, k))


def chev(a):
    return turn(S('M8.6 4.8 L15.8 12 L8.6 19.2', 3.2), a)


CHECK = 'M4.8 12.9 L9.9 18 L19.4 6.9'
TRI = P('M7.6 5.2 L18.6 12 L7.6 18.8Z', soft=3)
SKIP = P('M3.6 7.2 L10 12 L3.6 16.8Z', soft=2.4) + P('M13.4 7.2 L19.8 12 L13.4 16.8Z', soft=2.4)
BIN = (R(2.6, 4.2, 18.8, 2.8, 1.4) + S('M9 4.4 V3.2 Q9 2.6 9.6 2.6 H14.4 Q15 2.6 15 3.2 V4.4', 1.8)
       + P('M4.9 8.9 H19.1 L18.1 20.2 Q18 21.6 16.6 21.6 H7.4 Q6 21.6 5.9 20.2Z', soft=0.8))
PENCIL = turn(P('M9.3 3.4 Q9.3 1.6 11 1.6 H13 Q14.7 1.6 14.7 3.4 V4.6 H9.3Z', soft=.3) + P('M9.3 6.2 H14.7 V16.6 L12 21.8 L9.3 16.6Z', soft=.5), 45)
CAM = (P('M7.6 6.4 L8.9 4 Q9.3 3.4 10 3.4 H14 Q14.7 3.4 15.1 4 L16.4 6.4Z') + R(1.8, 5.8, 20.4, 14.6, 3.6))
LENS = C(12, 13, 5, True) + C(12, 13, 3)
VCAM = R(1.8, 5.4, 14, 13.2, 3.4) + P('M17.6 10.6 L21.6 7.6 V16.4 L17.6 13.4Z', soft=1)
BUST = C(12, 7.2, 4.9) + P('M3.4 20.4 Q3.4 13.9 12 13.9 Q20.6 13.9 20.6 20.4 Q20.6 21 20 21 H4 Q3.4 21 3.4 20.4Z', soft=.6)
MINI = C(0, -2.5, 2.1, True) + P('M-3.9 3.4 Q-3.9 .6 0 .6 Q3.9 .6 3.9 3.4Z', True, .4)
SPK = P('M2.6 9 H6.2 L11.6 4.4 V19.6 L6.2 15 H2.6Z', soft=1.6)
BELL = P('M12 3.4 Q18 3.6 18 10 Q18 14 20.2 16.6 H3.8 Q6 14 6 10 Q6 3.6 12 3.4Z', soft=1.4) + C(12, 3.2, 1.6) + P('M9 18.9 H15 Q14.6 21.8 12 21.8 Q9.4 21.8 9 18.9Z', soft=.3)
CAR = (P('M6 4.6 Q6.3 3.8 7.2 3.8 H16.8 Q17.7 3.8 18 4.6 L20 10.4 Q21.6 11 21.6 12.8 V17.8 H2.4 V12.8 Q2.4 11 4 10.4Z', soft=.6)
       + P('M7.7 5.9 H16.3 L17.5 9.6 H6.5Z', True, .4) + C(6.4, 13.8, 1.5, True) + C(17.6, 13.8, 1.5, True)
       + R(3.4, 17, 4, 4, 1.3) + R(16.6, 17, 4, 4, 1.3))
PAW = (G('<ellipse cx="0" cy="0" rx="2.1" ry="2.9" fill="currentColor"/>', 'translate(4.2 10.6) rotate(-22)')
       + G('<ellipse cx="0" cy="0" rx="2.2" ry="3.1" fill="currentColor"/>', 'translate(9 5.8) rotate(-6)')
       + G('<ellipse cx="0" cy="0" rx="2.2" ry="3.1" fill="currentColor"/>', 'translate(15 5.8) rotate(6)')
       + G('<ellipse cx="0" cy="0" rx="2.1" ry="2.9" fill="currentColor"/>', 'translate(19.8 10.6) rotate(22)')
       + P('M12 11.2 Q14.6 11.2 16.4 14.4 Q18.6 17.4 17.2 19.4 Q15.8 21.2 12 20 Q8.2 21.2 6.8 19.4 Q5.4 17.4 7.6 14.4 Q9.4 11.2 12 11.2Z'))
FOLDER = 'M2.2 6 Q2.2 3.8 4.4 3.8 H8.6 Q9.6 3.8 10.2 4.6 L11.4 6.2 H19.6 Q21.8 6.2 21.8 8.4'
CORNER = S('M3.6 8.8 V6 Q3.6 3.6 6 3.6 H8.8', 2.8)
OUT = S('M9.2 9.2 L4.4 4.4', 2.6) + P('M3 3 H9.4 L3 9.4Z', soft=1)
# Its top is after the Material icon "movie" (Google, Apache License 2.0): the four files say so in their first comment, keep that line when they are built anew.
# The clapper (owner, 2027-01-01): the top of the plain film clapper as he circled it, kept whole (round upper left,
# square upper right, three wide slots leaning back that stop short of the lower edge), only swung OPEN.
# Only a thin strip is left under the slots, so the gap stays black right up to the hinge (his retouch). The box is sharp along its top and round below (his sketch, same day);
# in it our own play, film holes and arrow, letter for letter as he picked them.
ARM = P('M4 3.1 H5 L7 7.1 H10 L8 3.1 H10 L12 7.1 H15 L13 3.1 H15 L17 7.1 H20 L18 3.1 H22 V7.65 H2 V5.1 A2 2 0 0 1 4 3.1Z', soft=0)
CLAP_ARM = turn(at(ARM, 0, 1.1), -10, 2, 9.6)
BOX = P('M2,9.6L22,9.6L22,19.4Q22,21.5 19.9,21.5L4.1,21.5Q2,21.5 2,19.4L2,9.6Z', soft=0)
STUDIO_BOX = P('M2,9.6L22,9.6L22,19.4Q22,21.5 19.9,21.5L4.1,21.5Q2,21.5 2,19.4L2,9.6ZM10.1,12L10.1,16.8L14.4,14.4ZM17.9,18.2Q17.5,18.2 17.5,18.6L17.5,19.45Q17.5,19.85 17.9,19.85L19.3,19.85Q19.7,19.85 19.7,19.45L19.7,18.6Q19.7,18.2 19.3,18.2ZM13.5,18.2Q13.1,18.2 13.1,18.6L13.1,19.45Q13.1,19.85 13.5,19.85L14.9,19.85Q15.3,19.85 15.3,19.45L15.3,18.6Q15.3,18.2 14.9,18.2ZM9.1,18.2Q8.7,18.2 8.7,18.6L8.7,19.45Q8.7,19.85 9.1,19.85L10.5,19.85Q10.9,19.85 10.9,19.45L10.9,18.6Q10.9,18.2 10.5,18.2ZM4.7,18.2Q4.3,18.2 4.3,18.6L4.3,19.45Q4.3,19.85 4.7,19.85L6.1,19.85Q6.5,19.85 6.5,19.45L6.5,18.6Q6.5,18.2 6.1,18.2Z', soft=0)
SEND_BOX = P('M2,9.6L22,9.6L22,19.4Q22,21.5 19.9,21.5L4.1,21.5Q2,21.5 2,19.4L2,16.8L13.7,16.8L12.37,18.12L14,19.75L18.2,15.55L14,11.35L12.37,12.98L13.7,14.3L2,14.3L2,9.6Z', soft=0)
CLAP = CLAP_ARM + BOX
HOME = P('M12 3.6 L20.8 11.2 H18.8 V19.2 Q18.8 20.4 17.6 20.4 H6.4 Q5.2 20.4 5.2 19.2 V11.2 H3.2Z', soft=1.8)
COG = ''.join(turn(R(9.8, 1.6, 4.4, 20.8, 1.5), a) for a in (0, 45, 90, 135)) + C(12, 12, 7.9) + C(12, 12, 3.3, True)
TXT = [(4.2, 18), (9.2, 11), (14.2, 18), (19.2, 11)]


def lines(al):
    o = ''
    for y, w in TXT:
        o += R({'l': 3, 'c': 12 - w / 2, 'r': 21 - w}[al], y - 1.3, w, 2.6, 1.3)
    return o


ICONS = {
    # the take and the player
    'play_button_rounded': TRI, 'ic_play': TRI, 'ic_play_arrow_24': TRI, 'ic_notification_play': TRI, 'ic_stat_playback': TRI,
    'pause_rounded': R(5, 4, 5.4, 16, 1.9) + R(13.6, 4, 5.4, 16, 1.9),
    'stop_rounded': R(4.6, 4.6, 14.8, 14.8, 3.8),
    'ic_fast_forward_24': SKIP, 'ic_fast_rewind_24': flip(SKIP),
    'ic_rewind_15s_24': S('M6.2 6.6 A8.3 8.3 0 1 1 3.9 14.6', 2.3) + P('M7.9 2.6 V9.2 L2.9 7.2Z', soft=1) + S('M7.9 11.2 L9.3 10.2 V15.6', 1.7) + S('M15.3 10.2 H12.3 V12.6 Q15.6 12 15.6 14 Q15.6 15.9 12 15.5', 1.7),
    'ic_volume_up_24': SPK + S('M14.6 9 Q16.6 12 14.6 15', 2.2) + S('M17.9 5.8 Q22.3 12 17.9 18.2', 2.2),
    'ic_volume_off_24': SPK + S('M15.4 9.4 L20.6 14.6 M20.6 9.4 L15.4 14.6', 2.4),
    'ic_speed_24': P('M2.2 15.2 A9.8 9.8 0 0 1 21.8 15.2 Q21.8 19.4 19.6 19.4 H4.4 Q2.2 19.4 2.2 15.2Z', soft=.4) + S('M11.4 15.2 L16.2 9.4', 2.2, True) + C(11.4, 15.2, 2, True),
    'undo_24px': S('M5 9 H14.2 Q20 9 20 14.2 Q20 19.4 14.2 19.4 H8', 2.8) + S('M9 4.4 L4.2 9 L9 13.6', 2.8),
    # the camera
    'camera_rounded': CAM + LENS + C(18.6, 9.1, .95, True), 'ic_camera': CAM + LENS + C(18.6, 9.1, .95, True),
    'ic_chip_videocam': VCAM + C(5.8, 9.2, 1.3, True),
    'ic_chip_photo_camera_front': CAM + at(MINI, 12, 13.2, 1.15),
    'ic_chip_switch_camera': CAM + S('M7.4 11.6 H16 M13.8 9.2 L16.4 11.6', 1.7, True) + S('M16.6 15 H8 M10.2 17.4 L7.6 15', 1.7, True),
    'ic_chip_video_camera_front': VCAM + at(MINI, 8.8, 12.2, 1.1),
    'ic_flashlight_on': P('M6.2 2.4 H17.8 V5.2 H6.2Z', soft=1) + P('M6.4 7.2 H17.6 L14.9 11.8 V20.4 Q14.9 21.6 13.7 21.6 H10.3 Q9.1 21.6 9.1 20.4 V11.8Z', soft=.8) + R(11, 12.6, 2, 4, 1, True),
    'ic_focus_target': S('M12 2.6 V6 M12 18 V21.4 M2.6 12 H6 M18 12 H21.4', 2.6) + C(12, 12, 5) + C(12, 12, 2.2, True),
    'ic_zoom': C(10.2, 10.2, 8) + S('M16.6 16.6 L20.8 20.8', 3.4) + S('M10.2 6.9 V13.5 M6.9 10.2 H13.5', 2.1, True),
    'fullscreen_rounded': CORNER + turn(CORNER, 90) + turn(CORNER, 180) + turn(CORNER, 270),
    'ic_zoom_out_map': OUT + turn(OUT, 90) + turn(OUT, 180) + turn(OUT, 270),
    'ic_photo': R(2, 3.4, 20, 17.2, 3.4) + P('M4.6 17.2 L9.4 10.8 L12.8 15 L14.9 12.6 L19.4 17.2Z', True, 1) + C(16.4, 8.2, 1.8, True),
    # files and doing
    'ic_folder_closed': P(FOLDER + 'V9 H2.2Z', soft=.3) + P('M2.2 10.6 H21.8 V18 Q21.8 20.2 19.6 20.2 H4.4 Q2.2 20.2 2.2 18Z', soft=.3),
    'ic_folder_open': P('M2 6 Q2 3.8 4.2 3.8 H8.2 Q9.2 3.8 9.8 4.6 L11 6.2 H17.4 Q19.6 6.2 19.6 8.4 H7 Q5.6 8.4 5 9.7 L2 16.4Z', soft=.2) + P('M7.2 10.4 H21.4 Q22.6 10.4 22.1 11.6 L18.8 19 Q18.3 20.2 17 20.2 H3.6 Q2.4 20.2 2.9 19 L6 11.3 Q6.4 10.4 7.2 10.4Z', soft=.3),
    'ic_delete': BIN + R(8.3, 11.6, 1.9, 7, .95, True) + R(13.8, 11.6, 1.9, 7, .95, True),
    'ic_delete_all': BIN + S('M9.4 12.6 L14.6 17.8 M14.6 12.6 L9.4 17.8', 2.2, True),
    'ic_share': S('M6 12 L17.6 5.6 M6 12 L17.6 18.4', 2.2) + C(5.6, 12, 3.6) + C(18, 5.4, 3.4) + C(18, 18.6, 3.4),
    'ic_save': P('M10.4 2.8 H13.6 V9 H17.4 L12 15.2 L6.6 9 H10.4Z', soft=1) + S('M3.6 14.6 V18 Q3.6 20.6 6.2 20.6 H17.8 Q20.4 20.6 20.4 18 V14.6', 2.6),
    'ic_content_copy': R(2.6, 2.2, 13.2, 15.2, 2.8) + R(6.6, 5, 15.4, 17.4, 3.6, True) + R(8.2, 6.6, 13.2, 15.2, 2.8),
    'ic_draw_edit': PENCIL, 
    'ic_rename': at(PENCIL, 2.6, -1.4, .84) + S('M4 21 H20', 2.5),
    'ic_edit_cut': S('M8 15.2 L17.6 2.8 M16 15.2 L6.4 2.8', 2.7) + C(5.8, 17.8, 3.9) + C(18.2, 17.8, 3.9) + C(5.8, 17.8, 1.6, True) + C(18.2, 17.8, 1.6, True) + C(12, 10, .9, True),
    'ic_open_in_new': S('M10 4.8 H6 Q3.6 4.8 3.6 7.2 V18 Q3.6 20.4 6 20.4 H16.8 Q19.2 20.4 19.2 18 V14', 2.6) + S('M11.4 12.6 L18 6', 2.8) + P('M14 2.8 H21.2 V10Z', soft=1),
    'movie_edit_24px': CLAP + G(S('M0 0 L7 -7', 6.4, True) + S('M1.4 -1.4 L6.6 -6.6', 3.4, False, 'butt') + P('M-.7 .7 L.2 -2.6 L2.6 -.2Z', soft=.4), 'translate(14.4 21.6)'),
    'ic_video_placeholder': CLAP + P('M10 12.8 L15 15.7 L10 18.6Z', True, 1),
    'ic_export_video': CLAP + S('M7 15.7 H15.4 M12.6 12.7 L15.8 15.7 L12.6 18.7', 2, True),
    # small talk
    'ic_check': S(CHECK, 3.3), 'ic_check_circle': C(12, 12, 10) + S('M7.2 12.5 L10.7 16 L17 8.7', 2.6, True),
    'ic_cross': S('M5.4 5.4 L18.6 18.6 M18.6 5.4 L5.4 18.6', 3.2),
    'ic_info': C(12, 12, 10) + C(12, 7.3, 1.6, True) + R(10.7, 10.4, 2.6, 7.4, 1.3, True),
    'ic_error': P('M8.4 2.8 H15.6 L21.2 8.4 V15.6 L15.6 21.2 H8.4 L2.8 15.6 V8.4Z', soft=2) + R(10.7, 6.2, 2.6, 7.2, 1.3, True) + C(12, 16.8, 1.6, True),
    'ic_arrow_back': S('M20 12 H5.4', 3) + S('M11 5.2 L4.2 12 L11 18.8', 3),
    'ic_arrow_right': chev(0), 'ic_arrow_left': chev(180), 'ic_expand_more': chev(90), 
    'ic_double_chevron': at(chev(0), -4.4, 1.8, .85) + at(chev(0), 4, 1.8, .85),
    'ic_more_vert': C(12, 4.8, 2.4) + C(12, 12, 2.4) + C(12, 19.2, 2.4),
    'ic_two_line_hamburger': R(3, 6.4, 18, 3.2, 1.6) + R(3, 14.4, 11.4, 3.2, 1.6),
    'ic_list': ''.join(C(4.4, y, 1.9) + R(8.6, y - 1.4, 13, 2.8, 1.4) for y in (5.2, 12, 18.8)),
    'ic_sort': R(2.8, 4.2, 18.4, 3, 1.5) + R(2.8, 10.5, 12.4, 3, 1.5) + R(2.8, 16.8, 6.6, 3, 1.5),
    'ic_grid': ''.join(R(x, y, 8.6, 8.6, 2.3) for x in (2.6, 12.8) for y in (2.6, 12.8)),
    'ic_notifications': BELL,
    'ic_settings': COG, 'ic_house': HOME + R(9.9, 13.6, 4.2, 7.8, 1.2, True),
    'ic_lock': S('M7.4 11 V7.6 A4.6 4.6 0 0 1 16.6 7.6 V11', 2.6) + R(4, 10, 16, 11.6, 3) + C(12, 14.6, 1.7, True) + R(11.2, 14.6, 1.6, 3.8, .8, True),
    'ic_person_24': BUST,
    'ic_mic': R(8, 1.8, 8, 12.6, 4) + R(8, 5.6, 3.6, 1.4, .7, True) + R(8, 8.6, 3.6, 1.4, .7, True) + S('M4.6 11 Q4.6 17.4 12 17.4 Q19.4 17.4 19.4 11', 2.3) + S('M12 17.6 V20.8 M8.2 21 H15.8', 2.3),
    'ic_audio': S('M8.6 17.6 V5.4 L19.6 3.4 V15.6', 2.4) + P('M8.6 4.6 L19.6 2.6 V7 L8.6 9Z', soft=.8) + C(6, 17.8, 3.6) + C(17, 15.8, 3.6),
    'ic_calendar': R(2.8, 4, 18.4, 17.4, 3.2) + R(1, 8.6, 22, 1.6, 0, True) + R(6.6, 1.8, 2.6, 4.6, 1.3) + R(14.8, 1.8, 2.6, 4.6, 1.3) + R(12.8, 13.6, 4.6, 4.4, 1.2, True),
    'ic_clock_widget': C(12, 12, 10) + S('M12 6.4 V12.4 L16 15', 2.3, True),
    'ic_visibility_off': P('M1.8 12 Q6 5 12 5 Q18 5 22.2 12 Q18 19 12 19 Q6 19 1.8 12Z', soft=.8) + C(12, 12, 4.1, True) + C(12, 12, 2) + S('M4.4 20.4 L19.6 3.6', 5, True) + S('M4.4 20.4 L19.6 3.6', 2.2),
    'ic_theme': P('M12 2.4 Q21.8 2.8 21.8 10.4 Q21.8 15 17.4 15 H15 Q13 15 13.6 17 Q14.6 21.6 11.4 21.6 Q2.2 20.8 2.2 12 Q2.4 3 12 2.4Z') + C(6.5, 12.2, 1.6, True) + C(8.6, 7.4, 1.6, True) + C(13.6, 6.2, 1.6, True) + C(17.8, 9.4, 1.6, True),
    'ic_wifi': S('M2.8 9.6 Q12 1.4 21.2 9.6', 2.8) + S('M6.8 14 Q12 9.4 17.2 14', 2.8) + C(12, 18.4, 2.3),
    'ic_forensics_pet': PAW, 'ic_vehicle_24': CAR,
    'hourglass_top_24px': R(4, 1.8, 16, 3, 1.5) + R(4, 19.2, 16, 3, 1.5) + P('M6.4 6 H17.6 V7.2 Q17.4 9.8 13.6 12 Q17.4 14.2 17.6 16.8 V18 H6.4 V16.8 Q6.6 14.2 10.4 12 Q6.6 9.8 6.4 7.2Z', soft=.4) + P('M9 16.6 Q9.6 14.6 12 13.4 Q14.4 14.6 15 16.6Z', True, .2),
    'ic_align_left': lines('l'), 'ic_align_center': lines('c'), 'ic_align_right': lines('r'),
    'ic_repair': S('M4.2 19.8 L13 11', 3.6) + P('M11.4 9.4 L14.6 12.6', soft=0) + sparkle(16.6, 7.2, 5.4) + sparkle(6.2, 6.4, 3.4) + sparkle(19.4, 17, 3.2),
    'ic_giftbox': R(2.2, 7.2, 19.6, 4.4, 1.3) + P('M3.8 13.2 H20.2 V19.4 Q20.2 21.6 18 21.6 H6 Q3.8 21.6 3.8 19.4Z', soft=.4) + R(11.1, 7, 1.8, 15, 0, True) + S('M12 7 Q6.4 6.8 6.8 4 Q7.6 1.6 12 7 Q16.4 1.6 17.2 4 Q17.6 6.8 12 7', 2),
    'ic_navigation': C(12, 12, 10) + P('M16.6 7.4 L13.6 13.6 L7.4 16.6 L10.4 10.4Z', True, .8) + C(12, 12, 1.2),
}
SLIDE = (R(2, 6, 20, 2.8, 1.4) + R(2, 15.2, 20, 2.8, 1.4) + C(14.6, 7.4, 5, True) + C(14.6, 7.4, 3.5)
         + C(9.4, 16.6, 5, True) + C(9.4, 16.6, 3.5))
LEG = S('M7 10.4 L3.2 8.2 M6.6 14 H2.4 M7.2 17 L3.8 19.8', 2)
RAY = R(11, 1.2, 2, 2.8, 1)
TURN = S('M19.9 9.4 A8.3 8.3 0 0 0 5.2 7.4', 2.8) + P('M3.4 3.6 L4.2 9.9 L10 7.6Z', soft=1)
ICONS.update({
    'ic_avc': R(1.8, 3.8, 20.4, 16.4, 3) + ''.join(R(x, y, 2.3, 2.1, .6, True) for x in (4.1, 8.6, 13.1, 17.6) for y in (5.5, 16.4)) + P('M10 9.8 L14.6 12 L10 14.2Z', True, 1),
    'ic_bitrate': SLIDE,
    'ic_custom_location': P('M1.8 6 Q1.8 3.8 4 3.8 H8.6 Q9.6 3.8 10.2 4.6 L11.4 6.2 H20 Q22.2 6.2 22.2 8.4 V18 Q22.2 20.2 20 20.2 H4 Q1.8 20.2 1.8 18Z', soft=.2)
        + P('M12 18.4 Q7.8 14.6 7.8 12 A4.2 4.2 0 0 1 16.2 12 Q16.2 14.6 12 18.4Z', True, .4) + C(12, 12, 1.5),
    'ic_debug': LEG + flip(LEG) + S('M8.6 4.6 L7.2 2.6 M15.4 4.6 L16.8 2.6', 1.9) + P('M7.6 7.6 Q7.8 3.8 12 3.8 Q16.2 3.8 16.4 7.6Z', soft=.4)
        + P('M6.6 9.2 H17.4 V15 Q17.4 21.6 12 21.6 Q6.6 21.6 6.6 15Z', soft=.6) + R(11.1, 11.4, 1.8, 10.6, .9, True),
    'ic_email': R(1.8, 4, 20.4, 16, 3.2) + S('M5 8 L12 13.4 L19 8', 2.1, True),
    'ic_format_background': R(2.2, 2.2, 19.6, 19.6, 4) + S('M7.2 17.4 L12 6.4 L16.8 17.4 M9 13.8 H15', 2.4, True),
    'ic_format_bold': S('M7.4 4.6 H12.4 Q16.2 4.6 16.2 8.1 Q16.2 11.6 12.4 11.6 H7.4 M7.4 11.6 H13.4 Q17.6 11.6 17.6 15.5 Q17.6 19.4 13.4 19.4 H7.4 V4.6', 3.7),
    'ic_format_italic': S('M10.4 4.4 H18 M6 19.6 H13.6 M14.2 4.4 L9.8 19.6', 3),
    'ic_fps': R(1.8, 7.6, 2.3, 8.8, 1.1) + R(5.7, 5.8, 2.5, 12.4, 1.2) + R(9.8, 3.8, 12.4, 16.4, 2.8) + P('M14 8.9 L19 12 L14 15.1Z', True, 1),
    'ic_github': S('M7.4 6.2 L2.6 12 L7.4 17.8 M16.6 6.2 L21.4 12 L16.6 17.8', 2.9) + S('M13.7 4.6 L10.3 19.4', 2.6),
    'ic_language': C(12, 12, 10.2) + G('<ellipse cx="12" cy="12" rx="4.4" ry="10.2" fill="none" stroke="#000" stroke-width="1.6"/>', '') + R(0, 8.1, 24, 1.6, 0, True) + R(0, 14.3, 24, 1.6, 0, True),
    'ic_lens': C(12, 12, 10.2) + C(12, 12, 7.3, True) + C(12, 12, 5.6) + C(9.9, 9.9, 1.6, True),
    'ic_lightbulb': P('M12 5 Q17.2 5.2 17.2 10.4 Q17.2 13 15.4 14.6 Q14.8 15.2 14.8 16.4 H9.2 Q9.2 15.2 8.6 14.6 Q6.8 13 6.8 10.4 Q6.8 5.2 12 5Z', soft=.6) + R(9, 18, 6, 1.9, .95) + R(10, 20.9, 4, 1.8, .9)
        + ''.join(turn(RAY, a, 12, 10.6) for a in (-100, -50, 0, 50, 100)),
    'ic_location': P('M12 22 Q4 15.4 4 9.8 A8 8 0 0 1 20 9.8 Q20 15.4 12 22Z', soft=.6) + C(12, 9.9, 3.2, True),
    'ic_screen_rotation': turn(R(8.5, 5.4, 7, 13.2, 2) + R(10.8, 15.4, 2.4, 1.3, .65, True), 45) + S('M13 2.8 Q20.2 2.6 21.2 9.6', 2.3) + P('M18.4 8.4 L23 7.9 L21.3 12Z', soft=.4) + S('M11 21.2 Q3.8 21.4 2.8 14.4', 2.3) + P('M5.6 15.6 L1 16.1 L2.7 12Z', soft=.4),
    'ic_split_file': R(1.8, 5, 7.6, 14, 2.4) + R(14.6, 5, 7.6, 14, 2.4) + ''.join(R(11, y, 2, 3.6, 1) for y in (2.4, 7.6, 12.8, 18)),
    'ic_update': TURN + turn(TURN, 180),
    'ic_vid_cam': ICONS['ic_chip_videocam'],
    'ic_watermark': R(1.8, 3.6, 20.4, 16.8, 3.2) + sparkle(16.6, 14.2, 4.4, True) + R(5, 15.2, 5.4, 1.9, .95, True),
    # the app's own sign in the status bar: Joybot's face, in the drawing the rooms' icons already use
    'ic_stat_notification': G('<ellipse cx="6" cy="5" rx="3.9" ry="4.5" fill="currentColor"/><rect x="1" y="3.5" width="1.4" height="3" rx=".7" fill="currentColor"/>'
        '<rect x="9.6" y="3.5" width="1.4" height="3" rx=".7" fill="currentColor"/><circle cx="4.25" cy="4.3" r="1.55" fill="#000"/><circle cx="7.75" cy="4.3" r="1.55" fill="#000"/><circle cx="4.25" cy="4.3" r=".75" fill="currentColor"/><circle cx="7.75" cy="4.3" r=".75" fill="currentColor"/>'
        '<path d="M4.7 7 Q6 8.3 7.3 7" fill="none" stroke="#000" stroke-width=".8" stroke-linecap="round"/>', 'translate(-.84 1.3) scale(2.14)'),
})
ICONS['ic_arrow_down'] = ICONS['ic_expand_more']
for n in ('ic_pause', 'ic_pause_24', 'ic_notification_pause'):
    ICONS[n] = ICONS['pause_rounded']
for n in ('ic_stop', 'ic_notification_stop'):
    ICONS[n] = ICONS['stop_rounded']

# After the outside look: bigger holes, fewer pieces, nothing that fills in at 18 units.
ARCS = S('M7.4 7.2 Q5 12 7.4 16.8', 2.4) + S('M3.9 4.4 Q.7 12 3.9 19.6', 2.4)
SPIN = S('M2.9 10 Q3.2 3.4 9.4 3.1', 2.5) + P('M9 1.3 L13 3.2 L9.2 5.4Z', soft=.8)
PALETTE = 'M 11.6 2.8 C 15.8 2.2 20.6 4.6 21.2 9 C 21.6 11.6 20.2 13.2 18.2 13.6 C 16.4 14 15.4 15 15.6 16.8 C 15.9 19.4 14 21.2 11.2 21.3 C 6.6 21.4 2.8 17.8 2.7 12.8 C 2.6 7.6 6.4 3.5 11.6 2.8 Z M 5.64 16.02 A 3 2.3 -35 1 0 10.56 12.58 A 3 2.3 -35 1 0 5.64 16.02 Z'
SHINE = R(10.9, .9, 2.2, 3.6, 1.1)
ICONS.update({
    'ic_export_video': CLAP + S('M7.6 15.7 L10.7 18.6 L16.4 12.6', 2.5, True),
    'ic_video_placeholder': CLAP + P('M9.2 11.9 V19.2 L15.7 15.55Z', True, 0),
    'ic_avc': R(1.8, 3.2, 20.4, 17.6, 3.2) + ''.join(R(x, y, 3.4, 2.3, .8, True) for x in (4.2, 10.3, 16.4) for y in (4.9, 16.8)) + P('M9.6 9.3 L14.9 12 L9.6 14.7Z', True, 1),
    'ic_focus_target': C(12, 12, 3.3) + ARCS + flip(ARCS),
    'ic_watermark': R(1.8, 3.6, 20.4, 16.8, 3.2) + P('M5.4 7 L9.4 9.3 L5.4 11.6Z', True, 1) + sparkle(16.2, 13.8, 4.9, True),
    'ic_screen_rotation': turn(R(7.7, 4.4, 8.6, 15.2, 2.6), 45) + SPIN + turn(SPIN, 180),
    'ic_rewind_15s_24': S('M6.3 5.7 A8.8 8.8 0 1 1 3.2 13.6', 2.2) + P('M7.9 1.5 V7.9 L2.8 5.8Z', soft=.8) + S('M8 10.9 L9.4 10 V16.6', 1.9) + S('M15.9 10 H12.7 V12.6 Q16.2 12 16.2 14.3 Q16.2 16.8 12.4 16.4', 1.9),
    'ic_navigation': VCAM + P('M8.8 16.9 Q5 13.6 5 10.9 A3.8 3.8 0 0 1 12.6 10.9 Q12.6 13.6 8.8 16.9Z', True, .3) + C(8.8, 10.9, 1.5),
    'ic_bitrate': R(1.8, 5.8, 10.6, 3.2, 1.6) + C(17.6, 7.4, 4.1) + R(11.6, 15, 10.6, 3.2, 1.6) + C(6.4, 16.6, 4.1),
    'ic_edit_cut': S('M8.3 14.8 L17.8 3.2 M15.7 14.8 L6.2 3.2', 3.2) + C(5.9, 17.6, 4.3) + C(18.1, 17.6, 4.3) + C(5.9, 17.6, 1.9, True) + C(18.1, 17.6, 1.9, True),
    'ic_split_file': R(1.6, 4.6, 7.4, 14.8, 2.4) + R(15, 4.6, 7.4, 14.8, 2.4) + ''.join(R(10.8, y, 2.4, 4.8, 1.2) for y in (1.6, 9.6, 17.6)),
    'ic_format_italic': S('M10.2 4.3 H18.4 M5.6 19.7 H13.8 M14.3 4.3 L9.7 19.7', 3.6),
    'ic_format_bold': S('M7 4.3 H12.4 Q16.5 4.3 16.5 7.9 Q16.5 11.5 12.4 11.5 H7 M7 11.5 H13.4 Q17.9 11.5 17.9 15.6 Q17.9 19.7 13.4 19.7 H7 V4.3', 3.7),
    'ic_mic': R(7.8, 1.6, 8.4, 12.8, 4.2) + S('M4.4 11 Q4.4 17.6 12 17.6 Q19.6 17.6 19.6 11', 2.5) + S('M12 17.6 V20.8 M8 21 H16', 2.5),
    'ic_flashlight_on': SHINE + turn(SHINE, -32, 12, 11) + turn(SHINE, 32, 12, 11) + R(5.4, 6.4, 13.2, 3, 1.2) + P('M5.8 11 H18.2 L15.4 14.4 V21 Q15.4 22.2 14.2 22.2 H9.8 Q8.6 22.2 8.6 21 V14.4Z', soft=.6),
    # the paint app's own palette (ic_jb_palette), with holes for the paint (owner, 2027-01-01)
    'ic_theme': '<path d="%s" fill="currentColor" fill-rule="evenodd"/>' % PALETTE + C(6.1, 9.6, 1.6, True) + C(10.3, 6, 1.6, True) + C(15.4, 6, 1.6, True) + C(18.7, 9.6, 1.6, True),
    'ic_language': C(12, 12, 10.2) + '<ellipse cx="12" cy="12" rx="5" ry="11" fill="none" stroke="#000" stroke-width="2"/>' + R(0, 11, 24, 2, 0, True),
})

# Where the rooms already have the picture, that one is used again, letter for letter.
# ic_close is a back arrow in every place that shows it, so it stays one.
ICONS['ic_close'] = chev(180)

OURS = {
    'ic_settings': 'ic_nav_setup', 'ic_home': 'ic_room_lobby', 'ic_speed_24': 'ic_fx_speed',
    'ic_broadcast_on_personal_24': 'ic_nav_remote', 'ic_notification_icon': 'ic_room_capture',
}
# The rooms' two clappers wear the same arm. Written into studiokit by build.py.
KIT = {
    'ic_room_studio': CLAP_ARM + STUDIO_BOX,
    'ic_send_to_studio': CLAP_ARM + SEND_BOX,
}
# Names still used by a screen that stays. The rest of the 128 leave with their screens and are not drawn.
# ic_close and ic_draw_edit are in the floating recorder: a branch of their own.
