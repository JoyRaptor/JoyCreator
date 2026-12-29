# My online library: check on a real phone (Note 9)

For P121. The steps have not been walked on a real phone yet. The test files have been: over the internet, through the
app's own code, on a computer. The style, the two still pictures and the font were taken; the moving picture and the
broken font were refused, as they should be.

## You need

- A test build of Joy Creator from `joy-creator` at `dada4713fe` or newer.
- The phone on a **USB cable** (flight mode cuts adb over Wi-Fi), and a computer with this repository.
- For step 9, a second Android phone with the same build. Without one, write "step 9 not done".
- The test folder. It is `tools/test-library/` in this repository, and its web address is

  `https://raw.githubusercontent.com/JoyRaptor/JoyCreator/joy-creator/tools/test-library/`

  Open that address + `joy-library.txt` in a browser first: you must see a short list of names. If not, the folder has
  not landed on `joy-creator` yet. Use no other website.
- The test card on the phone: `adb push tools/test-library/test-card.html /sdcard/Download/`

## The steps

Write "as expected" or what you saw instead for each one. PHOTO means a screenshot.

1. **Project.** Start a new Studio project with any upright video of about 5 seconds. Move the playhead to the **end** of
   the video. (A card put in front of the first clip meets a known fault and does not show.)
2. **Card.** Tool row: **Add** → **AI slide** → under "Place it as" choose **A full-screen clip** → **Import .html file** →
   `test-card.html`.
   - Expect "Animated slide added — preparing video in background", and the card after the video.
   - Tap the card on the timeline: white "Hello there" on dark grey. PHOTO 1.
3. **Open the library.** Double-tap the card on the timeline. "Slide code" opens. Tap **My online library**. PHOTO 2
   (address box still empty).
   - Type the address above, ending in `/`, then `?key=testmark121` right behind it. The mark is made up. It stands in for
     a private token, and step 10 looks for it.
   - Tap **Open**. Expect Styles, Pictures and Fonts, with "Warm paper" under Styles. PHOTO 3.
4. **Pick three things.** After each pick the sheets close and "Slide updated — re-rendering in background" shows. For the
   next one, double-tap the card and tap My online library again. It now opens on the list without asking for the address.
   - Styles → **Warm paper**: cream background, red underlined words. PHOTO 4.
   - Pictures → **Blue stripes**: stripes behind the red words, filling the card. PHOTO 5.
   - Fonts → **Brush**: the words in a round brush lettering, still red. PHOTO 6.
5. **Refusals.** Open the library again.
   - Pictures → **Moving ball**: "That picture moves by itself, and that would flicker in your film. Pick a still one. Your
     card stays as it was." PHOTO 7.
   - Fonts → **Broken font**: "That file isn't a font that works. Your card stays as it was." PHOTO 8.
   - Close the sheets. The card must look as in PHOTO 6.
6. **Undo and Redo.** Undo three times: the lettering goes, then the stripes, then the style, back to PHOTO 1. Redo three
   times: back to PHOTO 6. PHOTO after the third Undo and after the third Redo.
7. **Without internet.** Turn on flight mode. Leave the project, close Joy Creator from the recent apps, open it and the
   project again, and tap the card. It must look as in PHOTO 6. PHOTO 9. Open My online library: "No internet right now.
   What you already picked still works." PHOTO 10. **Stay in flight mode for step 8.**
8. **Film.** Tap Export, then **Export now**. Wait until it is finished and play the film. In the card's part: stripes, red
   underlined words and the new lettering in **every** frame, also the first; the words slide to the right; nothing
   flickers. PHOTO 11: the film stopped in the middle of the card. PHOTO 12: the card's first moment. Turn flight mode off.
9. **Second phone.** In Joy Creator's library, find the project, open its menu and tap **Share**. If it asks "Copy its files
   in first?", tap **Copy in and send**. Send the `.joy` file to the second phone, for example with Quick Share.
   - There, put the phone in flight mode, open the file with Joy Creator, and tap **Open in Studio** when it says the
     project is in your projects. Tap the card: it must look as in PHOTO 6. PHOTO 13.
   - Open My online library there: it must ask for an address, because yours did not travel. PHOTO 14.
10. **The mark must be nowhere.** On the computer:
    - `adb logcat -d > log.txt`, then search it for `testmark121`: expect **0** finds.
    - Copy the `.joy` file over, rename the copy to `.zip`, unpack it, and search all its files for `testmark121` and for
      `raw.githubusercontent.com`: expect **0** finds.
    - If there is a find, report only the file or log tag, never the line itself. Delete `log.txt` and the unpacked copy
      afterwards.
11. **Forget.** On the first phone, with internet on, open My online library and tap **Forget address**: "Address forgotten.
    Your projects keep what you picked." PHOTO 15. Close the sheets: the card must still look as in PHOTO 6.

## Report

The phone and Android version, the build's commit, steps 1 to 11 with "as expected" or what differed, and the photos. If
the app closes by itself at any step, note the step and save the log before going on. The log can hold private things:
keep it off the internet and out of this repository.
