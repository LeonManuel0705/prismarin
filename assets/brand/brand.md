# PRISMARIN Brand Guide

The PRISMARIN brand and the look of every bundled text: chat, sidebar, tab list, boss bars, MOTD, holograms and the web. A network that runs PRISMARIN sets its own name and colours under `branding` in `config.yml`, so these values are the defaults.

## Palette

| Role | Hex | MiniMessage tag | Usage |
|---|---|---|---|
| Primary | `#22D3EE` | `<color:#22D3EE>` | Brand color, gradient start, highlights, selected states |
| Accent | `#2DD4BF` | `<color:#2DD4BF>` | Gradient end, positive values, confirmations |
| Background dark | `#0F172A` | `<color:#0F172A>` | Icon/web backgrounds, never for chat text |
| Gold | `#FBBF24` | `<color:#FBBF24>` | Ranks, coins, records, premium context only |
| Text muted | gray | `<gray>` | Body text after the prefix, secondary info |
| Text dimmed | dark_gray | `<dark_gray>` | Separators, brackets, timestamps |
| Text bright | white | `<white>` | Player names, values the eye should land on |
| Error | red | `<red>` | Failures, denied actions |

Brand gradient: `<gradient:#22D3EE:#2DD4BF>`, always in this direction, never reversed.

## Chat prefix

```
<gradient:#22D3EE:#2DD4BF><b>PRISMARIN</b></gradient> <dark_gray>|</dark_gray> <gray>{message}
```

Rules:
- The prefix is the only bold element in a system message.
- Message body starts `<gray>`; emphasized values switch to `<white>` or `<color:#2DD4BF>`.
- Confirmations use `%success_prefix%` (body light green `#86EFAC`), errors `%error_prefix%` (body light red `#FCA5A5`), both after the identical prefix.
- Subsystems never invent their own prefixes; one network, one prefix.

Examples:

```
PRISMARIN | You were sent to the lobby.
PRISMARIN | BedWars starts in 5 seconds.
PRISMARIN | Your friend Notch is online now.
```

## Scoreboard layout (lobby)

```
   PRISMARIN               <- title: %brand%, brand gradient and bold
                           <- blank spacer
   Rank                    <- label: gray
    Premium                <- the rank in its own colour
                           <- blank spacer
   ◆ Coins: 12,480         <- ◆ and value in the currency colour, label gray
   ◆ Gems: 320
                           <- blank spacer
   Level 12                <- label gray, value #22D3EE
    ▮▮▮▮▮▯▯▯ 450/1,000     <- progress bar, numbers dark gray
                           <- blank spacer
   Online: 1,337           <- label gray, value #22D3EE
                           <- blank spacer
   lobby-1                 <- footer: the server name, #22D3EE
```

Labels gray, values in the colour of what they count, blank spacers between the groups. At most 15 lines, the limit of the Minecraft sidebar.

## Tablist layout

```
Header:
  <gradient:#22D3EE:#2DD4BF><b>PRISMARIN</b></gradient>
  <gray>Players online: <color:#22D3EE>1,337</color>

Footer:
  <gray>Ping: <color:#22D3EE>23 ms</color>
```

Player entries are sorted by rank weight; rank tag before the name in the rank color, name in white.

## Gradient usage rules

- The brand gradient is reserved for the word PRISMARIN, scoreboard titles and primary headings.
- Never apply the gradient to body text, numbers or player names.
- Never stack the gradient with additional colors inside the same segment.
- On dark backgrounds (`#0F172A`) the gradient carries the identity; on light surfaces use `#0F172A` text with a gradient underline or the emblem instead.
- Long strings (MOTD line 1 is the only exception) do not get per-character gradients; they become unreadable.

## Do / Don't

| Do | Don't |
|---|---|
| Unicode glyphs `◆ ●` as markers, success and errors shown by text colour | Emojis of any kind, check marks or crosses |
| Concrete, data-driven text: "BedWars starts in 5 seconds." | Motivational slogans: "Your adventure begins!" |
| Numbers grouped in the player's language: `12.480` in German, `12,480` in English | Raw unformatted values: `12480` |
| One prefix, one gradient direction | Per-feature prefixes or reversed gradients |
| German and English texts with identical keys | Hardcoded strings in Java |
| `<white>` to highlight the one value that matters | Rainbow highlighting of half the sentence |

## Logo usage

The logo is the wave P: a pixel sprite whose bowl curls in like a wave, with spray pixels breaking off the crest. It is drawn on a 13 × 14 pixel grid in flat colours, no gradients.

- `logo.svg`: the sprite on its own grid. Scale it only by whole numbers (2×, 3×, 4×) with nearest-neighbour scaling (`image-rendering: pixelated`), so no pixel blurs.
- `wordmark.svg`: sprite plus the pixel lettering PRISMARIN in white, for dark backgrounds.
- `wordmark-on-light.svg`: the same with navy lettering and darker spray pixels, for white or light backgrounds.
- `server-icon.svg` and `server-icon.png`: the sprite at 4× on `#0F172A`, 64 × 64, for the Minecraft server list.
- `assets/listing/icon.png`: the sprite at 48× on `#0F172A`, 1024 × 1024, for Hangar, Spigot and GitHub.
- Clear space around the sprite: at least two sprite pixels on every side.
- Do not recolor, rotate, outline, smooth or anti-alias the sprite. Preferred backgrounds: `#0F172A` or white.
