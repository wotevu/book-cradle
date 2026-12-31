<p align="center">
  <img src="docs/logo.png" alt="Book Cradle logo: three books on a shelf, one of them leaning" width="112">
</p>

<h1 align="center">Book Cradle</h1>

<p align="center">
  A novel reader for your <a href="https://github.com/grimmory-tools/grimmory">Grimmory</a> library and the EPUBs on your phone.
</p>

<p align="center">
  <a href="../../releases/latest"><img src="https://img.shields.io/github/v/release/wotevu/book-cradle?label=release&logo=github&color=7c6fe0" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/wotevu/book-cradle?label=license&color=e0a63c" alt="License: AGPL-3.0"></a>
  <a href="#requirements"><img src="https://img.shields.io/badge/Android-10%2B-34a853?logo=android&logoColor=white" alt="Android 10 or newer"></a>
  <a href="https://github.com/wotevu/book-cradle"><img src="https://img.shields.io/github/stars/wotevu/book-cradle?style=flat&label=stars&logo=github&color=d98a2b" alt="Stars on GitHub"></a>
  <a href="https://discord.gg/NXcJfQXV3Q"><img src="https://img.shields.io/badge/Discord-5865F2?logo=discord&logoColor=white" alt="Discord"></a>
</p>

<p align="center">
  <a href="#installation">Install</a> ·
  <a href="docs/features.md">All features</a> ·
  <a href="docs/roadmap.md">Roadmap</a> ·
  <a href="docs/building.md">Build it yourself</a>
</p>

<p align="center">
  <img src="docs/screens/library.webp" alt="The library, with covers, series and reading progress" width="24%">
  <img src="docs/screens/dictionary.webp" alt="A held word, with its meanings in a small box beside it" width="24%">
  <img src="docs/screens/read-aloud.webp" alt="A page being read aloud, with the spoken words marked" width="24%">
  <img src="docs/screens/colors.webp" alt="Choosing the colors of the page while reading" width="24%">
</p>

> [!CAUTION]
> **This app is very new and has many bugs.** It is in beta. If you find a bug, please report it in the [issues](../../issues) or on [Discord](https://discord.gg/NXcJfQXV3Q). That helps a lot!
>
> Some settings and features may be in odd places, because this is a personal project first and made to fit me. If something is not intuitive, tell me: I'm all ears and happy to move things around.

## Highlights

- **Stays in sync with Grimmory.** Your place, highlights, notes and reading times are kept on your server.
- **Works without a server too.** Open the EPUBs on your phone, or download books and read them offline.
- **Your page, your way.** Fonts, spacing, layouts, 15 color themes, endless scrolling or pages with a curl you can hold.
- **Read aloud** with any voice on your phone, also with the screen off.
- **Replace names and words** in the text, or only how they are spoken. Made for translated novels.
- **Hold a word to look it up** in dictionaries that work offline.
- **Taps, swipes and keys** do what you choose, from 33 actions.

[See the full list of features](docs/features.md)

## Requirements

| | You need | Good to know |
|---|---|---|
| **Android** | Android 10 or newer | Tested on a phone with Android 17, and in an emulator with 16 and 10. One download for every processor. Made for phones: it runs on tablets, but the [layout is not made for them yet](docs/roadmap.md#later-bigger-screens-and-other-systems) |
| **Grimmory** (optional) | 3.6 or newer | Tested with 3.6.0. The filters do not work with older ones. Sign in with name and password; single sign-on does not work yet |
| **Books** | EPUB | [Other formats](docs/roadmap.md) are planned |
| **Read aloud** (optional) | A text-to-speech engine | Most phones have one |
| **Dictionaries** (optional) | 8 to 37 MB each | Downloaded once, in the app |

Your server can be at home without a certificate: plain `http://` addresses work too, and the sign-in page tells you when a connection may not be encrypted.

## Installation

### Android

1. Download the newest `book-cradle-….apk` from the [latest release](../../releases/latest).
2. Open the file. If Android asks, allow your browser or file manager to install apps.
3. Open Book Cradle and sign in to your Grimmory server, or go on without one.

To update, install the newer file over the old one. Your settings and books stay.

### iPhone and iPad

*Work in progress.* The shared part of the app already builds for iPhone, but there is no app to install yet. It will need a Mac with Xcode, or a tool that installs apps without the App Store. The steps will be here once it runs.

### Windows, macOS and Linux

*Work in progress.* There is a window that signs in, shows the library and opens books, but its layout is still the one of a phone; [layouts for tablets and computers](docs/roadmap.md#later-bigger-screens-and-other-systems) are planned. [How to start it](docs/building.md#windows-macos-and-linux)

### Web

*Planned.*

## Help and ideas

Something does not work, or something is missing? [Open an issue](../../issues) or ask on [Discord](https://discord.gg/NXcJfQXV3Q). To work on the code, start with [CONTRIBUTING.md](CONTRIBUTING.md).

AI tools helped to write this project's code, tests and documentation. What it does and how it looks is my decision, and I read with it myself.

## License

[GNU Affero General Public License v3.0](LICENSE). You may use, change and share Book Cradle; if you hand out a changed version or let others use it over a network, share its source code under the same license.

Book Cradle is a separate project and not part of Grimmory. The fonts, libraries, dictionaries and pictures it uses are listed in the [credits](docs/credits.md).
