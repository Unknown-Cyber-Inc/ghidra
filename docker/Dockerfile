# syntax=docker/dockerfile:1.7
#
# Ghidra 12.2 with the Unknown Cyber extension baked in and ready to use:
# the image starts straight into the CodeBrowser with the Unknown Cyber panel
# docked on the right, in a pre-created project, with the first-run dialogs
# (user agreement, what's new, tip of the day) already dismissed.
#
#   docker build -t <registry>/unknowncyber/ghidra:1.1.0 -f docker/Dockerfile .
#
# Nothing secret is baked in.  See README.md § Docker and docker/compose.yml.

# Bump all three together. The checksum is the one GitHub lists for the zip on
# the Ghidra release page.
ARG GHIDRA_VERSION=12.2
ARG GHIDRA_DATE=20261016
ARG GHIDRA_SHA256=2c2cd776db3c1f6a097ba418922378ac3649cadd5e844a6f5f088ae628a7be67

# ---------------------------------------------------------------------------
# Stage 1: build the extension against a pristine Ghidra, then stage the files
# that make the GUI open ready-to-use (tool config + preferences).
# ---------------------------------------------------------------------------
FROM eclipse-temurin:25-jdk AS build
ARG GHIDRA_VERSION
ARG GHIDRA_DATE
ARG GHIDRA_SHA256

RUN set -eu \
    && apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl unzip python3 \
    && rm -rf /var/lib/apt/lists/*

RUN set -eu \
    && curl -fsSL -o /tmp/ghidra.zip \
        "https://github.com/NationalSecurityAgency/ghidra/releases/download/Ghidra_${GHIDRA_VERSION}_build/ghidra_${GHIDRA_VERSION}_PUBLIC_${GHIDRA_DATE}.zip" \
    && echo "${GHIDRA_SHA256}  /tmp/ghidra.zip" | sha256sum -c - \
    && unzip -q /tmp/ghidra.zip -d /opt \
    && mv "/opt/ghidra_${GHIDRA_VERSION}_PUBLIC" /opt/ghidra \
    && rm /tmp/ghidra.zip

# Release image scan fixes. On a Ghidra bump, rescan without each one first.
#  - Ghidra Server: a separate program for hosting shared projects. This image
#    only runs the GUI, which can still connect to a server elsewhere.
#  - guava 32.1.3: replaced with a patched release.
ARG GUAVA_VERSION=33.7.2-jre
ARG GUAVA_SHA256=b530942257fb935f8b2cfaa5f8eb5bd59c555fd8e8d01b8ce98912e077ea606c
RUN set -eu \
    && cd /opt/ghidra/Ghidra \
    && rm -rf Features/GhidraServer \
    && rm Framework/Generic/lib/guava-32.1.3-jre.jar \
    && curl -fsSL -o "Framework/Generic/lib/guava-${GUAVA_VERSION}.jar" \
        "https://repo1.maven.org/maven2/com/google/guava/guava/${GUAVA_VERSION}/guava-${GUAVA_VERSION}.jar" \
    && echo "${GUAVA_SHA256}  Framework/Generic/lib/guava-${GUAVA_VERSION}.jar" | sha256sum -c -

ENV GHIDRA_INSTALL_DIR=/opt/ghidra
WORKDIR /src
COPY gradlew ./
COPY gradle gradle
COPY UnknownCyberPlugin UnknownCyberPlugin
# buildExtension bundles the SDK jar and its Jersey runtime into lib/, so the
# unzipped extension is self-contained.  Installing under Ghidra/Extensions (the
# installation folder) is what makes Ghidra load it without the
# "File > Install Extensions" step or a restart prompt.
RUN set -eu \
    && chmod +x gradlew \
    && (cd UnknownCyberPlugin && ../gradlew --no-daemon -q buildExtension) \
    && mkdir -p /opt/ghidra/Ghidra/Extensions \
    && unzip -q UnknownCyberPlugin/dist/*.zip -d /opt/ghidra/Ghidra/Extensions \
    && test -f /opt/ghidra/Ghidra/Extensions/UnknownCyberPlugin/lib/UnknownCyberPlugin.jar \
    && test -f /opt/ghidra/Ghidra/Extensions/UnknownCyberPlugin/lib/magic-0.0.1.jar \
    && rm -f /opt/ghidra/Ghidra/Extensions/UnknownCyberPlugin/lib/*-src.zip

# User settings Ghidra will find under ~/.config/ghidra/ghidra_<version>_PUBLIC:
#  - tools/_code_browser.tcd: the stock CodeBrowser tool with the Unknown Cyber
#    plugin enabled and its window docked on the right (derived from Ghidra's
#    own defaultTools/CodeBrowser.tool, so nothing else changes);
#  - preferences: first-run dialogs pre-answered.
COPY docker/make_tool_config.py /tmp/make_tool_config.py
RUN set -eu \
    && SETTINGS="/seed/.config/ghidra/ghidra_${GHIDRA_VERSION}_PUBLIC" \
    && python3 /tmp/make_tool_config.py /opt/ghidra "${SETTINGS}/tools/_code_browser.tcd" \
    && printf '%s\n' \
        '#User Preferences' \
        'USER_AGREEMENT=ACCEPT' \
        'GhidraShowWhatsNew=false' \
        'SHOW_TIPS=false' \
        > "${SETTINGS}/preferences"

# ---------------------------------------------------------------------------
# Stage 2: runtime image.
# ---------------------------------------------------------------------------
FROM eclipse-temurin:25-jdk
ARG GHIDRA_VERSION
ARG APP_USER=ghidra
ARG APP_UID=10001

# X11/Swing runtime: AWT needs these shared libraries plus a font.
RUN set -eu \
    && apt-get update \
    && apt-get -y upgrade \
    && apt-get install -y --no-install-recommends \
        ca-certificates fontconfig fonts-dejavu-core libfreetype6 \
        libx11-6 libxext6 libxi6 libxrender1 libxtst6 libxrandr2 libxxf86vm1 \
    && rm -rf /var/lib/apt/lists/* \
    # A service manager from the Ubuntu base, unused here and built with an old Go.
    && rm -f /usr/bin/pebble \
    && useradd --create-home --uid "${APP_UID}" --shell /bin/bash "${APP_USER}"

COPY --from=build /opt/ghidra /opt/ghidra
COPY --from=build --chown=${APP_USER}:${APP_USER} /seed/.config /home/${APP_USER}/.config

# Default CA bundle for self-hosted systems: mount the CA's public certificate
# at this path and the plugin verifies against it.  If nothing is mounted the
# plugin ignores the variable and uses the JDK's public roots, so SaaS users
# need nothing.
ENV UNKNOWNCYBER_CA_BUNDLE=/etc/unknowncyber/ssl/unknowncyber-ca.crt
# JVM heap for Ghidra (passed to support/launch.sh); override with -e MAXMEM=8G.
ENV MAXMEM=4G

USER ${APP_USER}
WORKDIR /home/${APP_USER}

# An empty project whose saved state says "CodeBrowser is running", so opening
# it brings up the CodeBrowser (with the panel) instead of just the project
# window.  Created as the runtime user so the files and the ~/.config entries
# Ghidra writes while doing it are owned correctly.
RUN set -eu \
    && /opt/ghidra/support/launch.sh fg jdk NewProject "" "" \
        com.unknowncyber.ghidra.tools.NewProject "/home/${APP_USER}/projects" UnknownCyber \
    && test -f "/home/${APP_USER}/projects/UnknownCyber.gpr" \
    && test -f "/home/${APP_USER}/projects/UnknownCyber.rep/projectState" \
    && test -f "/home/${APP_USER}/.config/ghidra/ghidra_${GHIDRA_VERSION}_PUBLIC/tools/_code_browser.tcd" \
    && grep -q "^USER_AGREEMENT=ACCEPT" "/home/${APP_USER}/.config/ghidra/ghidra_${GHIDRA_VERSION}_PUBLIC/preferences"

# ghidraRun backgrounds the JVM, which would end the container, so launch in the
# foreground directly.  Runtime configuration (never bake these in):
#   -e DISPLAY=… -v /tmp/.X11-unix:/tmp/.X11-unix:ro
#   -e UNKNOWNCYBER_API_KEY=…   -e UNKNOWNCYBER_API_HOST=…
#   -v ./certs:/etc/unknowncyber/ssl:ro
ENTRYPOINT ["/bin/sh", "-c", "exec /opt/ghidra/support/launch.sh fg jdk Ghidra \"$MAXMEM\" '' ghidra.GhidraRun \"$@\"", "--"]
CMD ["/home/ghidra/projects/UnknownCyber.gpr"]
