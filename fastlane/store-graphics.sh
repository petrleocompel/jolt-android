#!/usr/bin/env bash
# Renders the Google Play icon and feature graphic into
# fastlane/metadata/android/en-US/images from the launcher artwork
# (app/src/main/res/drawable/ic_launcher_foreground.xml).
#
# Needs rsvg-convert and ImageMagick 7 (`magick`), and Roboto from the
# Android SDK (any platforms/android-*/data/fonts). The screenshots come from
# `bundle exec fastlane screenshots` instead.
set -euo pipefail

cd "$(dirname "$0")/.."
out=fastlane/metadata/android/en-US/images
sdk="${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null)}"
fonts="$(find "$sdk/platforms" -path '*/data/fonts/Roboto-Black.ttf' 2>/dev/null | head -1 | xargs dirname)"
[ -d "$fonts" ] || { echo "Roboto not found under $sdk/platforms/*/data/fonts" >&2; exit 1; }

green="#00E676"
bolt="M513,215 L705,215 L583,410 L730,410 L598,690 C560,770 500,805 430,805 C350,805 285,745 262,662 L372,620 C385,665 405,688 435,688 C465,688 485,665 497,635 L548,520 L390,520 Z"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

# Icon: 512 × 512, 32-bit PNG, the launcher's bolt on its light background.
# Full size: Play rounds the corners itself, with no adaptive-icon safe zone.
cat > "$tmp/icon.svg" <<SVG
<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 1024 1024">
  <rect width="1024" height="1024" fill="#FAFAFA"/>
  <path fill="$green" d="$bolt"/>
</svg>
SVG
rsvg-convert "$tmp/icon.svg" -o "$tmp/icon.png"
magick "$tmp/icon.png" -depth 8 "PNG32:$out/icon.png"

# Feature graphic: 1024 × 500, no transparency. The bolt on the remote's
# near-black, with a soft green glow behind it.
cat > "$tmp/feature.svg" <<SVG
<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="500" viewBox="0 0 1024 500">
  <defs>
    <radialGradient id="glow" cx="230" cy="250" r="300" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="$green" stop-opacity="0.28"/>
      <stop offset="1" stop-color="$green" stop-opacity="0"/>
    </radialGradient>
  </defs>
  <rect width="1024" height="500" fill="#0A0A0A"/>
  <rect width="1024" height="500" fill="url(#glow)"/>
  <g transform="translate(-35 -50) scale(0.6)">
    <path fill="$green" d="$bolt"/>
  </g>
</svg>
SVG
rsvg-convert "$tmp/feature.svg" -o "$tmp/feature.png"
magick "$tmp/feature.png" \
  -font "$fonts/Roboto-Black.ttf" -pointsize 92 -fill white -annotate +430+228 "Jolt Remote" \
  -font "$fonts/Roboto-Regular.ttf" -pointsize 34 -fill "#B8B8BD" -annotate +434+290 "Zap, vibe and beep your Pavlok." \
  -annotate +434+336 "Alarms it can't sleep through." \
  -font "$fonts/Roboto-Medium.ttf" -fill "$green" -annotate +434+382 "Pokes from friends, anywhere." \
  -alpha off -depth 8 "PNG24:$out/featureGraphic.png"

echo "Wrote $out/icon.png and $out/featureGraphic.png"
