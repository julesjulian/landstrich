# Landstrich

An Android live wallpaper that shows a quiet, label-free street map of where the phone is. The name is German: a *Landstrich* is a stretch of land, and *Strich* is also a drawn line.

<img src="docs/dusk.png" width="24%" alt="Map at dusk"> <img src="docs/midday.png" width="24%" alt="Map at midday"> <img src="docs/night.png" width="24%" alt="Map at night"> <img src="docs/settings.png" width="24%" alt="Settings screen">

- **Shade** follows the height of the sun: from nearly black at night to its lightest at midday (`Sun`). There are six palettes; the default, Sunset, goes from indigo over violet, rose and clay to sand (`Palette`). The side of the map facing the sun is slightly further into the day (`Light`).
- **Zoom** follows travel: the farthest point of the last hour sets the radius, from the neighborhood up to 100 km (`Zoom`). It can also be fixed.
- **Updates** happen about every 30 minutes, using Wi-Fi and cell location (`Updater`). A new picture is only swapped in while the wallpaper is hidden (`MapWallpaper`).
- **Settings** for palette, glow and zoom show a live preview at any time of day (`SettingsActivity`, `MapPreview`, `Options`).
- **Map data** comes as vector tiles from [OpenFreeMap](https://openfreemap.org) and is drawn with Android's own Canvas (`TileStore`, `VectorTile`, `MapPainter`). No API key and no libraries.

Needs Android 13 or newer. Made for a Pixel 6a.

## Install

Download the APK from [Releases](https://github.com/julesjulian/landstrich/releases), open it on the phone, and follow the setup steps in the app.

## Privacy

There is no account, no tracking and no server of its own. The app downloads the map squares around you straight from openfreemap.org, so that server can tell roughly where you are. Your location is otherwise only kept on the phone.

## Build

    ./gradlew assembleRelease        # or: gradle assembleRelease
    ./gradlew testDebugUnitTest

To draw sample maps on a computer:

    gradle testDebugUnitTest --tests '*PaintTest' -Dmap.out=/some/folder "-Dmap.jobs=name,40.735,-73.99,10,0.5,sunset"

(name, latitude, longitude, radius in miles, shade from 0 to 1 or a UTC time, optional palette id)

To sign with your own key, put `signing.properties` next to this file. See `app/build.gradle`.

## Credits

Map data © OpenMapTiles, data from OpenStreetMap, served by OpenFreeMap.

## License

The code is under the [MIT License](LICENSE). The map data and pictures of it are covered by the credits above.
