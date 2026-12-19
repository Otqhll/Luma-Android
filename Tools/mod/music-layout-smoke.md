# Music layout smoke check

Use a test account and a short local sample. A live music service is not needed to check the layout.

1. Open **Music**. On a mix, tap the title/artwork to browse, then return and tap the round play button. The first action must not start playback; the second must still start the existing mix when it has tracks.
2. With large system text and in split screen, verify that both mix titles and both import choices remain readable. Changing the width should not start playback, import anything, or move keyboard focus to a different action.
3. Play the sample. On a wide screen, open the queue using the list button next to the title. In a narrow window, use the existing player menu instead. Apple Music previews must not display this shortcut.
4. In the queue, start a different track and check the title, position, current label, and trailing actions. In a right-to-left language the actions should switch sides; playback order must not reverse.
5. Turn on TalkBack. Check the names of the browse/play buttons and seek with the native slider. If elapsed time no longer fits beside the title, the slider should still announce the time. Also check keyboard focus moving from the queue shortcut to the title on resize.
6. Reopen Music over a custom wallpaper and change the theme. Check title, metadata, icon, focus and press feedback against the **actual card fill**. The backdrop should remain still, with no change in playback or import permissions.

Quick repository check: `python3 -m unittest discover -s Tools/mod -p test_music_visual.py`.
