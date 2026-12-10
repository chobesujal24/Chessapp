# Chess sound sources

These Ogg recordings are from Kenney's [Impact Sounds](https://kenney.nl/assets/impact-sounds) and [Interface Sounds](https://kenney.nl/assets/interface-sounds), published under [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/). Credit: Kenney (kenney.nl). The files were retrieved from the CC0 audio mirror [open-game-sfx-index](https://github.com/Mcamento8/open-game-sfx-index/tree/34bbe8b525b5ceff3804915ea745532af11f6055/audio) at commit `34bbe8b525b5ceff3804915ea745532af11f6055`; see its SOURCES.md and audio licensing note.

`scripts/generate_move_sounds.py` mixes, low-pass filters, limits length and normalizes these recordings into the three packs of 44.1 kHz mono PCM WAVs. They are original mixes, not copies of proprietary chess sounds. Regenerate with Python packages numpy, scipy and soundfile; `--verify` compares output to the checked-in files. The mix is not a verified match to any particular sound reference and needs listening on real devices.
