# Owner's gripe list from phone testing (Dec 3 - Dec 13, handed over 2026-12-15)

The owner's own notes from using Joy Creator on his Note 20, copied as he wrote them (typos kept). Studio is most of
it; Joybot, JoyBrush and Library items are in here too. Some may already be fixed on joy-creator since: check the
code and `tasks/POINTS.md` before treating an item as open, and say which ones you found already done.

## Dec 3

In joybot I was hitting random suggestion buttons it supplied. It error editing and said
"I ran into a snag – the "author_sprite_animation" tool won't accept a short four-cell frame list for this sheet, so
it keeps refusing the request. The quickest fix I can do right now is to **place the whole "Sprite" sheet as a sprite
on your video** (so you see its frames immediately). Or, if you'd rather handle the animation yourself in Sprite Lab,
I can bring the sheet up there and show you the exact cell layout and tags. Just let me know which you prefer. I don't
have a tool to place a sprite sheet directly on the video timeline. The nearest thing I can do is open **Sprite Lab**
for you, where you can place the "Sprite" sheet on your video and position it on screen. Want me to take you there?"

It did nothing

## Dec 4

Fill brush isn't vector by default- it should be, along with all unibrush. Any problem with that?

Drag vertical on the brush should scrub its size dragging on the brush and then past a certain horizontal threshold
should cancil the size adjustment and instread change it into the color picker, returnto the threshold and it cancels
picking a color and goes back to being a vertical size scrubber. Long press should open its brushes settings (same as
always) This way you are getting many.

I tried drawing and I couldn't move or copy selection. I'm on the Note 20 so it's probably already fixed and I just
need the latest update. But if we haven't done all the parity for selection and moving copying and all the concepts
features - we need to get thst done

## Dec 5

You should be able to search for your file directly through joybot using natural language so enjoy bought what are
the past five things I've been working on or hey Joy bot I was working on a video a while back that's about 50 minutes
long and I was talking about security and joy bought will go and search titles look at dates read transcripts and get
back to you in order what it thinks it is and show you the thumbnails in the conversation and you can click the
thumbnails to start working on it or a little icon that says take me there and he'll fly you over to the library and
show you where it is amongst the other files.

We should have it connected so well through open router, claude or chatgbt so if you hook it to a capable model you
can say Joy bought draw me a dinosaur in parts and then take those parts and load them up as a puppet not only that
but make Sprite sheets of the eyes and the mouth and why are all that up in Avatar studio and put it together and make
a music video in studio with that dinosaur with visualizers in the background and text effects singing a song that I
give you.

Joybot here's a picture of my family and here's a picture of my mom find my mom and cut it out and draw a bunch of
hearts and stars around it

Joybit draw me a vector logo enjoy creator

We should have Joybot fully capable to look at art assess best probable rigs and ring them and edit them using natural
language so if I write one two three four five pins named and say Hey I want pin 1 and 2 to follow my shoulders and
four and five to sway the model will know how to rig that and even logic about it to see if there's any pins that are
missing and ask what to do about that and offer suggestions. Making a talking mouth should be as easy as saying hey
here's a Sprite sheet file that's 4x4 look at it and see which mouths work best which with each this mean cut it up
put it on my character and make it work at all the angles.

I tried to load up my video which had a Reverb and then I tried to put an audio filter to clean it up and no filter
went on disappointed about that.

I also thought about what if you don't need to edit a video in just a part like the audio what if I could go into the
library and then long click on a video or Ellipsis or something like that and it just brings up things I can do with
it and one of the things I can do is clean the audio tap that it asks what type of audio and it essentially is
whatever the effects dialogue is for that and press check and hit okay and then it just starts running in the
background on that video as a copy of the file and if I like it when it's done it notifies me it lets me compare the
original to the what it did and I can toggle and at that point I can either have that as an exported audio file or I
can have it just over right what was already recorded for the video so the video now has the new audio on it or I can
leave it as a copy and when I'm previewing I can just have little toggle with the effect so I can hear it as it's
playing on off uvr6 stands for ultimate vocal removal application and I hear it's open source and it has a whole bunch
of filters that I want you to look and see if it does things that we can't do and if they're is any way for us to
implement it on our app cheaply for android etc.

## Dec 12

The upper left volume gain bar is unreactive to gain when playing or scrubbing. It should ne reactive to both and
signal if the final mix is adding up to clipping or something useful if not we should remove it.

- The drawer needs reactive equipment measures with cool blue for nearly inaudiable, mint blue for quiet, studio
  green for standard voice speaking range yellow for shout, pink for volume and the whole bar should flash red. Left
  above and right below the volume amd turning volume should live update that section so equipment is showing how loud
  that slice is live. Pan bat should be perpendicular to volume so that up is left and down is right and the eq will
  update volume at that point with panning adjustments.
- Pinch zoom should zoom.in on video clip unless object is selected in wich case it still resizes the object
- if a video pr audiotape is muted it must go greyscale audio bands
- I can't tap to adjust a volume keyframes timing on the tape
- when I sped main clip up to 1.5x speed video and an audio clip with it the audio clip (not the video clip) would not
  preview smoothly it skipped instead of sounding faster and appear same length
- exporting after 100% stayed there for a while after with no % or details and felt like it hung
- there's staleness when I go from a clip with audio to a audio track to a pip woth audio on the mute ans time speed
  etc. I'll have clicked on the pip and it will say it's playing at 1.3x when that was the previous clip and muted when
  it's the previous thing I had muted. As soon as I click a new object that new objects settings must instantly change
  for everthing
- staleness with moving things and masking, at first I thought masking was broken because when I added a mask nothing
  changed and when I moved it nothing changed and things only cha.ged AFTER I moved the pip!
- sometimes when I press pause on the video the play doesn't get the memo and video keeps playing (they are time sped up)
- vislab layers need to be like any other layer where they can go on top of or behind things
- Joy Creator export failure:
  Cause: UNKNOWN - Export failed. Your project is safe — nothing was lost.
  Retry: not worth repeating as it is
  App: Joy Creator 4.0.0-beta10, Android API 33, Note 20
  Project: 1 clip, 7:05; sound: no, pip: yes, text: yes
  Error: Unknown
  The export could not start because it could not read your project. Please try again. Your project is safe.
- double tapping doant open the audio drawer because for some reason importing a pip is always default muted. Fist
  that np reason to not expand the drawer and second that's a bad behavior because it's not doing what double tap is
  supposed to do and third Doubleday should open the audio drawer and the options drawer
- I brought the playhead to the very beginning of the file and I added a clip and to my chagrin not only did the clip
  come in after the first clip when the playhead was at the beginning but it had completely offset every single layer
  in Ripple incorrectly so now layers that were on the previous clip one at the end of it and at the beginning of clip
  two. It inserted itself meaning that the clips that were normally after clip one and straddling clip one and two
  were now straddling the new clip and the newly renumbered clip 3 and then when I hit undo that brought them back but
  it didn't bring them back to the place that they were originally at so everything got messed up and unaligned my
  entire project and all the time I spent on it I then had to go and reorder and worse this is the second time I had
  to do that it's infuriating
- somebody made it so that the playhead pin no longer reaches all the way down the timeline so when I expand sound
  drawers I can't line things up the playhead pin should completely cover and go all the way down and only stop once
  it's reached the toolbox at the bottom

## Dec 13 - more problems to solve

Tried to cut a video pip - several issues. 1. The yellow dotted lone on the playhead sis not move to show which clip
would be cut if snip is pressed (thsts it's whole.purpose) 2. When it cut the pip it did not keep both sides it cut
everything past the payhead (that's the part I wanted to keep this occasion). Drayying to trim did not work either as
trimming the left hand only ate into the end.

This is part of a greater family of bugs having to do with the start of play I suspect they are related:
- not being able to keep a trim of a audio object
- videos playing after pause ( at least for a while)
- not starting right up or updating exactly when I move the playhead. Preview has been not easy to find single frames
  to remove. Even when I zoom in I cant pick out a frame to trim off sometimes. It just won't show until after I export
  and see if flash up on the screen for a frame
- audio still.feels like a second class citizen.
- rows I last tappen on or scrubbed with in an empty space should have some sort of color or texture demarcation that
  they were th last lane touched so that when I load a pip or new object that's the first place the app will try to
  put it if it's open. If there's not enough room t will put the new object in a lane above or insert a new lane
- the pip lanes category is a mess. Move and lanes are two swperste drawers and need to be merged. And organized. I
  asked it to move up a lane amd so it did am illegal move overlapping an object in the lane above it. Options shoupd
  have mever allowed thst. Drawer should have buttons move lane : up or down(greyed out if blocked), up into new & down
  into new with an icon showing a new lane getting inserted between old ones for an object to get wedged in between.
  There should be the trib front end and extend full (for objects that are able to do that loke text images sprites
  etc) a button to move beginning of clip.to share with x other object and you can pick or select on timeline to align
  - should have ending alignment as well and centering in time
- objects are still not able to be named. I can't see or change there names - how xan I reference things to joybot
  without names? This was requested a while ago and I thought it was already finished.
- the vislab "lyric flight looks great on scrub but thin on preview and non existent on export"
- text lab text looks great on export and preview, however preview sometimes flashes static text version when
  scrubbing or playback
- I go to a frame in the middle of the project I export one frame of that image I cancel the export it brings me back
  in to the editor but the preview frame is now on the first frame of the project meanwhile the playhead hasn't moved
  so why if the playhead hasn't moved is the preview jumping around it's disorienting.
- the reorder window does not show the first frame of each clip that is being reordered instead it showed the exact
  same frame for all three because all three were originally part of one clip that I had cut up but when I cut it up
  for the reorder I need to see the frames the first frames of each cut
