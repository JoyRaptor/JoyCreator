# Screens left thin or stretched after turning the phone (12-04)

**What was wrong.** On screens kept in a centred column (Settings pages such as Watermark), turning the phone sideways
could leave them stretched, and turning back left a thin strip down the middle. The side margins were changed in the
middle of Android's layout step, and the request to lay the contents out again was lost.

**What changed.** `ui/size/ContentColumn` asks again once that step is over.

**Failing first:** emulator run 47335955365, phone profile, Watermark screen: stretched sideways, then a thin column
upright. **After:** run 47339590228, same script: correct sideways and upright; Library, Settings and Capture lobby also
look right on the phone and tablet profiles. No crashes in either.

**Not covered:** the sweep could not open several rooms (Joybot, JoyBrush, SpriteLab, VisLab, TextLab, Avatar, Trash;
Settings on the phone profile; Capture and Studio on the tablet): its tap labels are guesses. Not tried on a real phone.
