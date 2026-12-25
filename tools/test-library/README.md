# A small web folder for checking "My online library"

Studio's "My online library" reads one web folder of the person's own. This is one to try it with, on a real phone too:
the steps are in `tasks/jobs/ONLINE_LIBRARY_PHONE_CHECK.md`. The app itself does not use it.

- `joy-library.txt`: the list the app reads first.
- `warm-paper.css`, `stripes.png`, `hill.svg`: a style and two still pictures. The app takes them.
- `moving.svg`, `broken.ttf`: a picture that moves by itself, and a text that only calls itself a font. The app refuses both.
- `brush.ttf`: the font Pacifico, unchanged, under the SIL Open Font License 1.1, which is in `brush-OFL.txt`. It is the
  same file as `app/src/main/assets/textlab/fonts/pacifico.ttf`. Its licence reserves no font name.
- `test-card.html`: the card to put into a project first. It goes on the phone and is not in the list.
- `make_test_files.py`: makes everything here again, except the font and its licence.

All but the font was made for this project and has the project's own licence.