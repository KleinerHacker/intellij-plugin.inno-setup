# Security Policy

## Supported Versions

Security fixes are released for the latest version only. Please update to the newest version from the JetBrains Marketplace
before reporting a problem.

## Reporting a Vulnerability

**Please do not describe a vulnerability in a public issue or pull request.**

1. Open the [Security tab](https://github.com/KleinerHacker/intellij-plugin.inno-setup/security) of this repository and
   choose **Report a vulnerability**. Only the maintainer can read the report.
2. If that button is not available, open an
   [issue](https://github.com/KleinerHacker/intellij-plugin.inno-setup/issues) that only asks for a private way to get in
   touch, without any details about the problem.

A helpful report contains:

- the version of the plugin, the IDE and the operating system
- what an attacker can achieve, and what the user has to do for it to happen
- a minimal script or project that shows the problem
- whether the project was trusted or opened in Safe Mode

You will be informed once the report has been examined and when a fix is released.

## Scope

A project can come from anyone. Opening one that is **not trusted** (Safe Mode) must therefore not

- start any program, including the Inno Setup compiler and built installers
- send data from the computer to other machines or access foreign network shares
- change or delete files, apart from the build configurations the plugin itself creates in the `.build` folder

Anything that breaks one of these rules is a vulnerability. The same applies to a **trusted** project if it can do more than
the user asked for, for example send environment variables to a network share while a script is only being edited.

A crafted file that slows the IDE down or uses up its memory is a bug. If it contains no other danger, it may be reported as a
normal issue.

## Out of Scope

- **Building and running a trusted project.** Inno Setup scripts can start arbitrary programs while they are compiled, and
  installers can do anything the user may do. Only trust projects whose origin you know.
- **Inno Setup itself.** Please report problems of the compiler or of generated installers to the
  [Inno Setup project](https://jrsoftware.org/isinfo.php).
- **The IntelliJ Platform.** Please report problems of the IDE to JetBrains.
