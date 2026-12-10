# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Inferred from the existing app and supplied redesign brief: people who want a calmer Android home screen and a deliberate way to choose which apps are available during work, home, exercise, and sleep.

## Product Purpose

Inferred: ClearSpace is an on-device Android launcher that keeps a short list of important apps visible, adds a reflective pause before selected apps open, and helps users spend focused time on activities they choose.

## Positioning

Inferred: app access is shaped at the launcher entry point through user-chosen profiles and an intentional pause, without accounts or a remote service.

## Operating Context

Inferred: used as an optional replacement Android home screen; the user opens apps from a small curated list or the full launcher app list.

## Capabilities and Constraints

- Existing implementation includes app favorites and hiding, selectable app icons or rows, an intentional pause with an optional reminder after a chosen 10-minute visit, a timed focus session, a daily intention, a reflection, optional weather and step counting, and a seven-day progress view.
- Pause and focus choices apply when launching from ClearSpace. Android does not let this launcher block apps opened through notifications, links, or other launchers; the focus view filters this launcher's own list.
- Preferences and progress are stored locally. There is no account, backend, analytics, or ads. Weather lookup uses Open-Meteo and GeoNames.
- The user requested activity profiles for work, home, training, and sleep, a brief pause before distracting apps with an option to open briefly or return, and a weekly view of fewer interruptions and reclaimed time.
- The weekly interruption and reclaimed-time history is new and can only accumulate from implementation onward.

## Brand Commitments

The user confirmed the visible app name “ClearSpace” and supplied `ClearSpace Android digital minimalism concept.png` as the visual reference. The screen copy is Bosnian/Croatian/Serbian Latin.

## Evidence on Hand

- Existing Android app code and runtime features in this project.
- Supplied ClearSpace design reference image.
- No historical interruption or reclaimed-time data is available.

## Product Principles

- Keep the important apps easy to reach.
- Make focus choices understandable and reversible.
- Let the user decide which apps are available in each activity profile.
- Report only progress the device has actually recorded.
- Keep personal data on the device except for the existing weather lookup.
