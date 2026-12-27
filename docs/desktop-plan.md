# LumaPlay Desktop Plan

LumaPlay Desktop is a separate Windows/JVM launcher. The Android application and
PojavLauncher native core are not desktop-compatible, so the desktop target must
not depend on Android modules or native Android code.

## What can be reused

- The LumaPlay name, colors, navigation concepts, and dark sidebar visual design
  can inform a desktop Compose UI. The Android composables themselves remain
  Android-specific and are not dependencies of the desktop module.
- Existing project metadata, licensing, attribution, and the Mojang version
  manifest conventions can be referenced. The desktop implementation talks to
  Mojang's official endpoints directly and maintains its own JVM data types.
- General Minecraft launcher concepts (version metadata, artifact hashes,
  launch arguments, and Microsoft/Xbox/Minecraft account flow) transfer, but
  Android service, storage, lifecycle, and native-runtime code does not.

## What must be rewritten

- A JVM desktop application shell and Compose Multiplatform UI.
- Mojang manifest parsing, vanilla client/library/asset installation, SHA-1
  validation, and Windows game process creation. The Android downloader and
  PojavLauncher runtime cannot be used for desktop.
- Microsoft device-code sign-in, Xbox Live/XSTS exchange, Minecraft ownership
  verification, and profile retrieval using desktop-compatible HTTP and browser
  APIs. The client ID is supplied by the user's configuration and is never
  embedded in source or build output.
- Desktop-specific configuration and filesystem paths. Authentication tokens
  are held in memory only in this milestone.

## Milestones

### Milestone 1 — Windows vanilla foundation (this change)

- Add an isolated Compose Multiplatform Desktop/JVM Gradle module and a dark
  sidebar home screen labeled **Unofficial modified version**.
- Read the official Mojang version manifest, download a selected vanilla
  version's metadata, client, libraries, and assets, and verify published
  SHA-1 values before accepting files.
- Add Microsoft device-code authentication, Xbox/Minecraft token exchange,
  ownership/profile checks, and launching an installed vanilla version for the
  signed-in owner.
- Add a Windows Actions build that creates an MSI installer and uploads it as
  an artifact. Game files and upstream legal documents are not packaged.

### Milestone 2 — Desktop reliability and account experience

- Add persistent, protected account/session storage and account management.
- Improve downloads with cancellation, resumability, progress reporting, and
  repair/reverification for already-installed versions.
- Support selecting a Java runtime appropriate to each Minecraft version and
  provide clearer diagnostics for runtime and launch failures.

### Milestone 3 — Feature parity and distribution

- Add desktop profile/settings management, launch configuration, and selected
  launcher features after reviewing their portability and legal constraints.
- Expand platform support and installer/update/release automation only after
  Windows vanilla launch is stable.

## Configuration and distribution notes

Set `LUMAPLAY_MICROSOFT_CLIENT_ID` in the environment, or add
`microsoft.clientId=<application-client-id>` to
`~/.lumaplay/desktop.properties`. Register the client for Microsoft's public
client/device-code flow and the Xbox Live sign-in scope. The client ID is not a
secret, but must be configured by the operator rather than hardcoded.

The MSI contains only the launcher. Minecraft files are fetched from Mojang's
official endpoints at runtime; neither game files nor upstream legal documents
are bundled.
