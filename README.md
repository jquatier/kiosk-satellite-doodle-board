<img src="assets/icon.png" alt="" width="96" align="right">

# Doodle Board

The whiteboard on the fridge, on your wall tablet. A card for [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite) native dashboards that anyone in the house can draw on with a finger: a note for whoever gets home next, a drawing from the kids, a score to settle.

<p align="center"><img src="docs/board-light.png" alt="The Doodle Board card: a white canvas with a child's drawing of a house, a sun and grass, a row of round buttons along the bottom for the pen colors, line width, undo and delete, and the note switcher at the end of the row" width="640"></p>

No accounts, no typing and nothing to set up. Walk up, pick a color and draw.

## Ways to use it

- **Leave a note on the way out.** "Back at 6", "Dog has been fed", "Dinner is in the oven".
- **Let the kids draw.** Their picture stays on the wall until someone makes room for the next one.
- **Keep a running list.** Milk, eggs, batteries: whoever notices adds a line.
- **Play a game.** Tic-tac-toe, hangman, dots and boxes. A note each, and the board keeps the score.
- **Greet a guest or the sitter.** The Wi-Fi name, bedtime, where the snacks are.
- **Say something nice.** Good luck on the test. Happy birthday. Welcome home.

Each of these can be its own note. The arrows flip between them, so a shopping list does not have to share the board with a dinosaur.

## What it does

- **Draw with a finger** in six colors and three line widths
- **Several notes**, up to 50. The arrows flip between them and the plus starts a new one
- **Undo** takes off the last line
- **Delete asks first**, so a stray tap does not lose a drawing
- **Light and dark.** The canvas follows the dashboard, or takes a background color of your own
- **Tools on any side.** The buttons sit along the bottom, top, left or right of the card. Left on Automatic, the card picks the side that leaves the drawing the most room
- **Any size.** Make the card as large or as small as you like. A note keeps its shape on every card
- **Notes stay on the tablet.** Nothing leaves the kiosk

<p align="center"><img src="docs/board-dark.png" alt="A note on a dark dashboard: Back at 6 handwritten in white and underlined in red, with a smiley underneath. The tools run down the left side and the note switcher sits in the bottom corner" width="640"></p>

The first pen is the ink color: black on a light canvas and white on a dark one. A note written in it stays readable when the dashboard changes from day to night.

## Two cards

### Doodle Board

The board itself. Put it on a dashboard at whatever size suits the wall. The buttons stay finger-sized on every card. A smaller card has fewer of them:

| Card | Tools | Notes |
| --- | --- | --- |
| Large | Six colors, line width, undo, delete | Arrows, the count and a new note |
| Medium | One pen that changes color with each tap, line width, undo, delete | Arrows, the count and a new note |
| Small | Pen, undo, delete | Arrows |
| Smaller still | Pen, undo | Next note |
| Very small | The drawing only | None |

<p align="center"><img src="docs/board-small.png" alt="A small Doodle Board card: the same drawing above one pen button, undo, delete and two arrows" width="320"></p>

The tools have a strip of their own, so nothing is drawn underneath them.

### Doodle Board Peek

A small card for a dashboard where the board has no room. It shows the note last drawn on, and a tap opens the full board in a popup.

<p align="center"><img src="docs/peek.png" alt="The Doodle Board Peek card: a small version of the house drawing with no tools, and 10m in the corner for when it was last drawn on" width="240"></p>

When someone has drawn something new, the peek **draws it again, line by line**, the way it was drawn. It repeats every so often until somebody opens the board, which is how the rest of the house finds out there is something to look at. It can also say how long ago the note was drawn on, such as `10m` or `3h`.

Both cards show the same notes.

## Settings

Every setting is on the card, under the card's name in the dashboard editor.

### Doodle Board

| Setting | Choices | Default |
| --- | --- | --- |
| Toolbar side | Automatic, Left, Right, Top, Bottom | Automatic |
| Light or dark | Follow the dashboard, Light, Dark | Follow the dashboard |
| Background color | Any color | White on light, near black on dark |
| One note only | On, off | Off |
| Lock: show notes, no drawing | On, off | Off |

**Automatic** puts the tools along the bottom, or down the left of a card that is much wider than it is tall.

With a background color and **Follow the dashboard**, the tools and the ink go light or dark to suit the color.

### Doodle Board Peek

| Setting | Choices | Default |
| --- | --- | --- |
| Replay a new doodle | Every 10 seconds, 30 seconds, minute or 5 minutes, Once, Never | Every 30 seconds |
| Show when it was last drawn on | Off, Time or date, How long ago | How long ago |
| Popup height | 200 to 1200 | 440 |
| Toolbar side, Light or dark, Background color, One note only, Lock | As on the board | As on the board |

The last row applies to the board in the popup. The time is written in the dashboard's own font and text size, so it matches the cards around it.

## Ideas for a family dashboard

- **One board for everyone.** Turn on **One note only** for a single shared board with no pages. Its bin clears the board, after asking.
- **A drawing that stays up.** Turn on **Lock** to show the notes without the tools. Nothing can be drawn over or deleted from that card. Unlock it in the card's settings to change the picture.
- **A board in the hallway, a peek in the kitchen.** Put the full board on one dashboard page and a peek on another page of the same tablet. The peek replays whatever is new.
- **Match the room.** A background color turns the card into a yellow sticky note, a chalkboard or the color of the wall behind the tablet.
- **Left-handed household.** Set the toolbar side to Right, so a hand does not cover the drawing.

<p align="center"><img src="docs/board-locked.png" alt="A locked card on a dark dashboard: the drawing with no tools, and only the arrows to flip between notes" width="480"></p>

## Good to know

- **Notes live on that tablet.** Every Doodle Board card on a kiosk shows the same notes, and each kiosk has its own. A note drawn in the kitchen does not appear on the tablet upstairs.
- **There is no phone view.** The notes are not in Home Assistant and cannot be seen from the Home Assistant app.
- **A new note needs room.** The plus shows on medium and large cards. A small card flips between the notes there are.
- **One finger at a time.** The card follows a single touch, so two people cannot draw at once.
- **Deleting is final.** Undo takes back lines, not a deleted note.
- **Uninstalling deletes the notes.** So does **Clear** under **Storage** on the plugin's page in Kiosk Satellite. Updating the plugin keeps them.
- **The wording is English.** "Draw with a finger" and "Delete this note?" are not translated yet.

## Requirements

- Kiosk Satellite 2026.12.18 or later, with native dashboards
- A touchscreen

It needs nothing from Home Assistant: no integration, no helper and no entity.

## Installation

### Community Plugins (Recommended)

Doodle Board is listed in [Community Plugins](https://kiosksatellite.com/plugins/). Use the button below to open it in your Kiosk Satellite and install it.

[![Install in Kiosk Satellite](https://kiosksatellite.com/img/badges/plugin-add.svg)](https://kiosksatellite.com/redirect/plugin/?repository=jquatier/kiosk-satellite-doodle-board)

Or search for `Doodle Board` in **Settings > Plugin Manager > Browse plugins** in Kiosk Satellite.

### Manual

1. Open **Settings > Plugin Manager** in Kiosk Satellite and turn on **Enable Plugins**.
2. Choose **Add plugin**, paste `https://github.com/jquatier/kiosk-satellite-doodle-board` and choose **Preview**.
3. Review the plugin and choose **Trust and install**.

### After installing

Turn **Doodle Board** on in Plugin Manager. Then edit a native dashboard, choose **Add card** and pick **Doodle Board** or **Doodle Board Peek** under Information.

## Where it sends data

Nowhere. The notes are files in the plugin's own storage on the kiosk. The plugin makes no network connection, asks for no access to Home Assistant, the camera or the microphone, and the only permission it uses is to show its cards.

## Development

The card is one texture drawn by [`BoardCard.java`](src/io/github/jquatier/doodleboard/BoardCard.java), which also takes the touches. [`Notes.java`](src/io/github/jquatier/doodleboard/Notes.java) keeps the notes, one small text file each. The peek's time is written by its template, [`assets/cards/peek.json`](assets/cards/peek.json), from data the plugin publishes.

With a JDK and the Android SDK (`ANDROID_HOME` set, with `platforms;android-35` and `build-tools;35.0.0`):

```sh
python3 tools/test.py       # the tests, on any JVM
```

```sh
python3 tools/build.py      # dist/doodle-board-<version>.zip
```

```sh
python3 tools/preview.py    # the pictures in docs/, drawn without a kiosk
```

`tools/preview.py` draws the card with its own code onto a stand-in for Android's drawing classes, so a change to the layout can be looked at before it reaches a tablet. Fonts differ a little from a kiosk's.

Publishing a GitHub release builds the ZIP and attaches it, with the version taken from the tag.

## License

[Apache-2.0](LICENSE)
