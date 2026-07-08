# ALOL-TPA

A Paper/Spigot Minecraft plugin that adds teleport request, home, and back functionality to your server.

## Features

### Teleport Requests (TPA)
- **`/tpa <player>`** - Request to teleport to another player
- **`/tpahere <player>`** - Request another player to teleport to you
- **`/tpaccept`** - Accept an incoming teleport request (works for both `/tpa` and `/tpahere`)
- **`/tpacancel`** - Cancel or decline a teleport request

### Home System
- **`/sethome`** - Save your current location as home
- **`/home`** - Teleport to your saved home location
- **`/back`** - Teleport to your last death location(with Safe spot)

## Requirements

- **Java 25** or higher
- **Paper/Spigot 1.20+** (API version 1.20)
- **Maven** for building

## Installation

1. Build the plugin:
   ```bash
   mvn clean package
   ```

2. Copy the generated JAR file from the `target/` directory to your server's `plugins/` folder:
   ```bash
   cp target/tpaplugin-1.0-SNAPSHOT.jar /path/to/server/plugins/
   ```

3. Restart your server or reload plugins

## Building

This project uses Maven for dependency management and building. The configuration includes:

- **Maven Compiler Plugin** - Compiles code with Java 25
- **Maven Shade Plugin** - Packages dependencies into a fat JAR
- **Paper API** - Latest Paper/Spigot API for development

To build:
```bash
mvn clean package
```

The compiled plugin JAR will be available in the `target/` directory.

## Project Structure

```
src/main/
├── java/           # Plugin Java source code
└── resources/
    └── plugin.yml  # Plugin configuration and command definitions
```

## Configuration

All plugin configuration is defined in `src/main/resources/plugin.yml`. The plugin automatically handles:
- Command registration
- Command descriptions and usage
- Plugin metadata (name, version, author)

## Author

**Gautam**

## License

This plugin is provided as-is. Feel free to modify and use it as needed.

---

**Note:** This is a Minecraft server plugin. Ensure your server software supports plugins and Java 25 before installation.
