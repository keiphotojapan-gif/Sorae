# Spatial Crystal Engine 3.0 — Optical geometry & Backdrop migration

## Implementation

- Single ULTRA material policy. VINYL / CD / DVD retain their case proportions and established camera/pose/extraction. The case has a thin transmissive lid, beveled rim, black tray, actual raised perimeter/ribs, hollow hinge barrels, latches and molded hub. The disc is an independently movable annular mesh.
- Filament 1.68.1 glTF renderer: one shared native engine and offscreen scene, HDR procedural studio strip lights and IBL, directional key, AO and contact shadows. Lid: KHR_materials_transmission + IOR 1.59, with a 2048px transmission atlas. Molded parts: volume/thickness and absorption. Disc: separate clearcoat. Do not combine the clearcoat/IOR/transmission flags on a single ubershader material; the pinned provider strips conflicting features.
- Ground shadow: projected silhouettes of case and disc along the same key-light direction, independent feathered contact patch. This is a compositing approximation, **not** a native ground shadow catcher or ray tracer.
- One dedicated GL worker. Visible stable static artwork requests a snapshot after 550ms, priority hero/selected, bounded queue of eight pending requests, cancel on disposal/pose changes; no per-frame main-thread GL work and no global bitmap cache. The native renderer is reused across tracks. Projection is retained during scrolling, extraction, live video, driver failure and for software story exports. Runtime refraction is screen-space, not full path tracing.
- Backdrop source provenance: uploaded AndroidLiquidGlass-kmp archive, commit 28df770f7a7b4e5aec58b3a27e4e242c72739625 (Backdrop 2.0.2, Apache-2.0). Its internal/Shaders.kt git blob is f5f3678c168512a98b6986fe00c5ef7c5c034587. The common renderer is relocated into the existing Android package; retain the record-once compositor, resolution scaling, Android compatibility bridge and local export backdrop. Corner-radius selection now uses centered coordinates. Existing caller shape, clip, layout, gestures, animation timings, and settings remain intact. No upstream demo UI is installed; rim-only and low-API fallbacks remain intentional.
- No extra servers, assets downloaded at runtime or paid APIs. Meshes and procedural textures are generated locally. Native screenshots, transparency quality, hardware/driver behavior, video handoff, scroll timing and device performance still require on-device QA.

## Technical references

The implementation uses the following consulted specifications, source/API references and real packaging descriptions. These are references only, not copied artwork or imported models.

1. [Filament material guide: normals, refraction, transparent shadows](https://google.github.io/filament/Materials.html)
2. [Filament rendering equations and occlusion](https://github.com/google/filament/blob/main/docs/Filament.md.html)
3. [Filament 1.68.1 glTF AssetLoader: material extensions](https://github.com/google/filament/blob/v1.68.1/libs/gltfio/src/AssetLoader.cpp)
4. [Filament 1.68.1 UbershaderProvider: incompatible feature combinations](https://github.com/google/filament/blob/v1.68.1/libs/gltfio/src/UbershaderProvider.cpp)
5. [Filament 1.68.1 Android View: AO and refraction](https://github.com/google/filament/blob/v1.68.1/android/filament-android/src/main/java/com/google/android/filament/View.java)
6. [Filament 1.68.1 RenderableManager: shadow flags](https://github.com/google/filament/blob/v1.68.1/android/filament-android/src/main/java/com/google/android/filament/RenderableManager.java)
7. [Filament 1.68.1 LightManager: contact shadows](https://github.com/google/filament/blob/v1.68.1/android/filament-android/src/main/java/com/google/android/filament/LightManager.java)
8. [Filament indirect lighting shader](https://github.com/google/filament/blob/main/shaders/src/surface_light_indirect.fs)
9. [Khronos transmission](https://github.com/KhronosGroup/glTF/blob/main/extensions/2.0/Khronos/KHR_materials_transmission/README.md)
10. [Khronos volume](https://github.com/KhronosGroup/glTF/blob/main/extensions/2.0/Khronos/KHR_materials_volume/README.md)
11. [Khronos IOR](https://github.com/KhronosGroup/glTF/blob/main/extensions/2.0/Khronos/KHR_materials_ior/README.md)
12. [Khronos clearcoat](https://github.com/KhronosGroup/glTF/blob/main/extensions/2.0/Khronos/KHR_materials_clearcoat/README.md)
13. [Khronos volume / IOR / specular application notes](https://www.khronos.org/blog/using-the-new-gltf-extensions-volume-index-of-refraction-and-specular)
14. [Filament OpenGL volume compatibility issue — device QA caveat](https://github.com/google/filament/issues/9630)
15. [Demco transparent polystyrene cover and tabs](https://www.demco.com/cd-jewel-cases)
16. [ULINE clear outer shell and black tray dimensions](https://www.uline.com/Product/Detail/S-5671/CD-Cases-and-Mailers/CD-Jewel-Cases-Black-Tray)
17. [Blank Media Printing black tray and front retaining clips](https://www.blankmediaprinting.com/cd-jewel-case-black-1-disc)
18. [Studio Depot molded hinges and front clips](https://www.studiodepot.com/polyline-cd-jewel-case-clear-black-tray-polystyrene-automatable-assembled-py-mjbxty-blk-200.html)
19. [Full Compass injection-molded case and hub](https://www.fullcompass.com/prod/085938-american-recordable-media-cd-jewel-case-w-tray-jc-1-b-cd-jewel-case-single-black-tray)
20. [SVP three-part case, toothed hub and tray](https://www.svp.co.uk/UNBRAND005-100)
21. [Spectrum Media Group hinged tray construction](https://www.spectrumcd.com/packaging-supplies/packaging-supplies-categories/multi-disc-jewel-cases/)
22. [Uploaded Backdrop source snapshot](https://github.com/Kyant0/AndroidLiquidGlass/tree/28df770f7a7b4e5aec58b3a27e4e242c72739625)

## Verification

CI Check runs Android unit tests, PrimaryTabLayoutTest, EditorialLayoutTest and CrystalSpecTest, plus APK assembly and the backend Go checks. CrystalSpecTest includes physical-part bounds/normals, view-entry hysteresis, reduced motion, projection, atlas geometry and changing ground silhouettes. Device QA is still necessary: repeated vertical/horizontal scrolling, rapid track changes, transparent cover reflections, animation/clip handoff, dark/light themes, all glass controls and PNG/MP4 export.
