# NoxPhone relay

The server the phones connect to for messages, calls, Instacraft and SnapCraft. It runs as a standalone Java 21 program.

## Origin

`src/main/java` started as the relay from Nox's upstream repository, [sillyuh0-bit/phone-mod](https://github.com/sillyuh0-bit/phone-mod) at `b51c79996dc6275a9612f78452292d9686c2a796` (`relay/`). The first commit that adds this folder is that code unchanged, so later commits show every NoxPhone+ change as a diff. Upstream's Paper plugin wrapper (`plugin/RelayPlugin.java`, `plugin.yml`) isn't included; this build only runs standalone. See [LICENSING.md](../LICENSING.md) for the attribution and licensing status of upstream code.

## Build and run

```
gradlew :relay:jar          # relay/build/libs/phone-relay.jar
gradlew :relay:relayChecks  # regression checks (also part of gradlew check)
java -jar phone-relay.jar   # writes relay.properties and relay-data/ in the working folder on first start
```

`java -jar phone-relay.jar cmd help` lists the admin commands. They talk to the running relay through its loopback-only admin socket.
