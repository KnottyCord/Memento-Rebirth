# Memento firmware

The stock firmware is Memento Electronics' property and is not redistributed here.

Owners have shared the last official update (v6.02, build `KOT49H.20170727`) on the
[FredMiranda forum thread](https://www.fredmiranda.com/forum/topic/1636818) (25" `Memento_25.zip`,
35" `Memento_35.zip`). Put a copy here locally if you want to run the research tools in
`tools/research/`; `.gitignore` keeps it out of git.

**Do not flash the update.** It rewrites the bootloader, boot and logo partitions and passes
`--wipe_media`, which erases the photos. Nothing in this project needs it.
