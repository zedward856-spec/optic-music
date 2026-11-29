# Optic Music

Plain-Java Android music player (`com.zedward.music`), built by hand without Gradle:

    ./build.sh            # builds build/optic-music.apk (VC / VN env vars override version code / name)
    ./build.sh install    # also installs on the POCO (SERIAL=... to pick a device)

Highlights: queue + MediaSession service, liquid-glass UI (tilt-lit), EQ / reverb / speed / pitch,
output selector (auto / speaker / earpiece / Bluetooth), home-screen widgets, lock-screen media
overlays (`lockscreen/`), YouTube-cover fetcher (`tools/`).

Current version: see `VC` / `VN` at the top of `build.sh`.

The signing key (`debug.keystore`) is not in the repo: `build.sh` makes a new one on first run. To update an app
already installed from another key, copy that key here first (or uninstall the old app).

License: MIT (see `LICENSE`). The bundled fonts (Orbitron, Share Tech Mono) are under the SIL OFL, see `assets/fonts/`.
