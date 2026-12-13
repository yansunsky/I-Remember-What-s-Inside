# I Remember What's Inside

[简体中文](README.md) · English · [Report an issue](https://github.com/yansunsky/I-Remember-What-s-Inside/issues)

**Which chest did I put the emeralds in?** Walk down the aisle and look for the stack. IRWI shows the items you left in each container, right beside the block. The preview keeps the slot layout and stack counts, with a timestamp underneath.

![A double chest and a barrel with separate inventory previews](publication/preview.png)

## Try it

Place `irwi-0.0.7.jar` in your Minecraft 1.21.1 client’s `mods` folder. Launch with NeoForge 21.1.235 or a newer build for 1.21.1. The server needs no installation.

Open a chest, put something in it, and close it. Walk up to the chest to see the preview. Empty it and close it again to clear the panel and timestamp.

> IRWI remembers what you saw when you closed the container. If a friend takes an item or a hopper adds one, open and close the container again to refresh the preview. Memories stay on your device, separated by world or server and dimension.

## Press `I` to cycle modes

| Mode | When previews appear | Default | Range |
| --- | --- | --- | --- |
| Nearby | As you approach a container | 6 blocks | 1–32 blocks |
| Always | Whenever a container is within the distance limit | 32 blocks | 1–128 blocks |
| Targeted | After you hold the crosshair on a container | 400 ms | 0–5000 ms |

Press `K` to change distances, delay, and container categories. All categories start enabled. Hidden categories still update when you close a container. **Done** applies changes immediately and saves them to `config/irwi-client.toml`. **Esc** discards edits. Rebind either key under **Options → Controls → Key Binds**.

## Container support

- Chests, double chests, barrels, furnaces, dispensers, lecterns, and other vanilla containers keep their slot layouts. All shulker box colors share one toggle. Each location has its own memory.
- With **Sophisticated Backpacks** installed, placed backpacks show storage and upgrade slots. Held and nested backpacks leave those previews untouched.
- Modded containers can work automatically if IRWI can match the menu to a block and read standard synced item slots. Custom menus may need separate support. Ender chests and decorated pots are excluded.

## Build from source

With JDK 21, run `./gradlew build` from the repository root (`.\gradlew.bat build` on Windows). The JAR appears in `build/libs/`.

## License and credits

© 2026 yansunsky · [GNU LGPL version 3 only (LGPL-3.0-only)](LICENSE). Game assets shown in screenshots belong to their respective owners.

[Chest Preview](https://modrinth.com/mod/chest-preview) by Hackartem inspired the panel design. IRWI uses its own renderer and vanilla container textures.
