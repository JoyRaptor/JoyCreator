/**
 * Every word the Remote page shows or reads out, in ONE place (for translation).
 * Static page text carries data-s="key" (its text) and data-s-label="key" (its hover label and spoken name);
 * script text uses T('key', {name: value}). tools/check_remote_page.py checks that every key used exists and
 * that every control has a label.
 */
const STRINGS = {
    // Sign-in
    'login.title': 'Joy Creator Remote',
    'login.hint_code': 'Enter the code shown on the phone',
    'login.hint_password': 'Enter your Remote password',
    'login.code': 'Pairing code',
    'login.password': 'Password',
    'login.open': 'Open',
    'login.use_password': 'Use password instead',
    'login.use_code': 'Use the pairing code instead',
    'login.wrong': 'That did not match. Check the phone and try again.',
    'login.wait': 'Too many tries. Wait {seconds} seconds.',
    'login.error': 'Could not reach the phone.',
    // Top bar and status band (information, not buttons)
    'bar.joybot': 'Joybot: help and settings',
    'status.rec': 'REC',
    'status.paused': 'PAUSED',
    'status.idle': 'IDLE',
    'status.live': 'LIVE',
    'status.nostart': 'Recording did not start. Press Record again.',
    'status.starting': 'Starting the camera',
    'status.waiting': 'Still waiting for the camera',
    'status.unsupported': 'this browser cannot show the phone\'s video format',
    'status.battery': 'BAT {percent}%',
    'status.free': '{gb} GB free',
    'status.watchers': '{n} watching',
    // Strip controls
    'rec.start': 'Start recording',
    'rec.stop_menu': 'Recording: pause or stop',
    'rec.pause': 'Pause',
    'rec.resume': 'Resume',
    'rec.stop': 'Stop',
    'torch': 'Torch',
    'sound': 'Sound from the phone',
    'lens.row': 'Cameras',
    'lens.front': 'Front camera',
    'lens.wide': 'Wide camera',
    'lens.tele': 'Telephoto camera',
    'lens.ultra': 'Ultra-wide camera',
    'lens.unknown': 'Camera',
    'lens.not_switchable': 'This phone does not let apps switch to this lens yet',
    'video': 'Live picture. Pinch or drag up and down to zoom.',
    'zoom': 'Zoom {ratio}x',
    // Joybot's panel
    'panel.title': 'Joybot',
    'panel.close': 'Close',
    'panel.quality': 'Picture quality (recordings too, from the next one)',
    'panel.quality_auto': 'Auto',
    'panel.quality_low': 'Low',
    'panel.quality_high': 'High',
    'panel.alarm': 'Find my phone',
    'panel.alarm_ring': 'Ring the alarm',
    'panel.alarm_stop': 'Stop the alarm',
    'panel.status': 'Full status',
    'panel.cameras': 'Camera setup',
    'panel.password': 'Password',
    'panel.password_new': 'New password (6 to 64 characters)',
    'panel.password_old': 'Current password',
    'panel.password_save': 'Save password',
    'panel.password_saved': 'Password saved. Browsers are signed out; the pairing code still works.',
    'panel.password_needs_code': 'This Wi-Fi is trusted, so you came in without a code. Setting a password asks for the code once.',
    'panel.password_bad': 'That password was not accepted.',
    'panel.trust': 'Trust this Wi-Fi',
    'panel.trust_warn': 'When it is on, anyone on that Wi-Fi can watch and control this phone without a code. It switches itself off on any other network.',
    'panel.trust_phone': 'It is switched on or off on the phone, in the Remote screen. A browser can only see it.',
    'panel.password_reset': 'Set your Remote password again.',
    'panel.trust_on': 'Trusted: this Wi-Fi opens without a code',
    'panel.trust_off': 'Not trusted: a code is needed',
    'panel.chat': 'Can I help you with any of this?',
    'panel.chat_send': 'Ask',
    'panel.chat_none': 'I do not know that one yet. Try: quality, alarm, status, camera, password, trust.',
    'panel.sign_out': 'Sign out of this browser',
    // Details
    'detail.uptime': 'Uptime',
    'detail.data': 'Data sent',
    'detail.watchers': 'Watchers',
    'detail.network': 'Network',
    'detail.battery': 'Battery',
    'detail.storage': 'Storage',
    'detail.memory': 'Memory',
    // Joybot warnings
    'warn.storage': 'Storage is filling fast: about {minutes} minutes left at this rate.',
    'warn.battery': 'Battery is dropping fast: about {minutes} minutes left.',
    'warn.quality': 'The picture kept stopping, so the next recording will be in Low quality, the saved film too. Tap High under Picture quality to keep it sharp.',
    'chat.reply_quality': 'Picture quality is in this panel, under Picture quality. It counts from the next recording, and the saved film gets the same quality.',
    'chat.reply_alarm': 'The alarm rings on the phone. Use Find my phone.',
    'chat.reply_status': 'Full status is below: uptime, data sent, watchers and network.',
    'chat.reply_camera': 'Camera setup lists each lens. The phone can switch to the main camera of each side for now.',
    'chat.reply_password': 'You can set a password below. The pairing code stays the default.',
    'chat.reply_trust': 'Trust this Wi-Fi is below. It is off until you switch it on.'
};

/** The text for a key, with {name} slots filled. A missing key shows itself, so it is easy to spot. */
function T(key, vars) {
    let s = Object.prototype.hasOwnProperty.call(STRINGS, key) ? STRINGS[key] : key;
    if (vars) for (const k in vars) s = s.split('{' + k + '}').join(String(vars[k]));
    return s;
}
