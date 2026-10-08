# vim: set ft=just:
set shell := ["bash", "-euo", "pipefail", "-c"]

GHIDRA_VERSION := "12.1.4"
GHIDRA_DATE := "20260921"

@default:
    just --list

# Build the extension zip into UnknownCyberPlugin/dist (needs GHIDRA_INSTALL_DIR)
build:
    cd UnknownCyberPlugin && ../gradlew --no-daemon buildExtension
    cd UnknownCyberPlugin/dist && sha256sum *.zip > checksum

# Build the Ghidra docker image with the extension baked in and the CodeBrowser pre-configured
docker-build TAG="1.1.0" IMAGE="virusbattleacr.azurecr.io/unknowncyber/ghidra":
    docker build --build-arg GHIDRA_VERSION={{GHIDRA_VERSION}} --build-arg GHIDRA_DATE={{GHIDRA_DATE}} \
        -t {{IMAGE}}:{{TAG}} -f docker/Dockerfile .

# Run the image (X11 forwarding, named volumes for settings and projects)
docker-run:
    docker compose -f docker/compose.yml run --rm ghidra

# Remove build output
clean:
    rm -rf UnknownCyberPlugin/build UnknownCyberPlugin/dist UnknownCyberPlugin/.gradle

# Download Ghidra into ./ghidra (for local builds without a system install)
fetch-ghidra:
    mkdir -p ghidra
    curl -fsSL -o ghidra/ghidra.zip "https://github.com/NationalSecurityAgency/ghidra/releases/download/Ghidra_{{GHIDRA_VERSION}}_build/ghidra_{{GHIDRA_VERSION}}_PUBLIC_{{GHIDRA_DATE}}.zip"
    unzip -q -o ghidra/ghidra.zip -d ghidra
    echo "export GHIDRA_INSTALL_DIR=$(pwd)/ghidra/ghidra_{{GHIDRA_VERSION}}_PUBLIC"
