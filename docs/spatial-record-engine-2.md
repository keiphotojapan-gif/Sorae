# Spatial Record Engine 2.0 — implementation stage 1

Design contract: Q1–Q25 of the 2026-12-30 design review. Static artwork now uses a runtime-generated glTF collector's sleeve and the Android-only Filament 1.68.1 renderer. Desktop, live video, AutoMix transitions and unsupported native surfaces keep the original 2D artwork.

- Unit square, 0.12 depth, 0.12 outline radius, 0.02 bevel; normals and connected geometry tested.
- Rest pose Y 15°, X -12°, perspective vertical FOV 35°.
- Nonmetallic resin (roughness 0.58), procedural neutral environment reflection, no network assets or floor reflection.
- Front is real art; side strip comes from edge pixels; spine and generated back use only real supplied metadata.
- Home release cards, home large flow cards, search and static detail headers use the same component. Top Picks has overlapping slots, center selection, and soft spring in native pose. Animated cards deliberately use their original artwork and decoder.
- Three texture ceilings: 2048/1024/512. Default high quality. Existing reduced-motion/blur modes stay low; performance mode selects balanced.
- No changes to audio, network, authorization, database or video pipelines.

Validation boundaries:
* Check Android compile, shared UI tests, and APK on CI.
* Top Picks slots are separate native scenes with Compose stacking, not one shared depth-tested three-object scene yet.
* Ordinary settled, non-video, non-AutoMix, non-full-bleed portrait now-playing sleeves opt into native artwork. All other player cases (including docking, the recorded layer, lyrics/queue collapse, landscape and full-bleed) retain original compositing. Mini player stays 2D. Validate native/Compose layer interaction on a real Android device.
* Need device tests for alpha/compositing with Liquid Glass, texture orientation/color, depth/neighbor exposure, touch hit-testing, scrolling, lifecycle, memory and FPS. No claim of visual or performance verification until tested.
* Do not remove the original audio, video or artwork request paths. If native initialization or texture preparation fails, use the original artwork.

## Runtime correction (2026-12-30)

- Sleeve thickness 22%, resting yaw 24° and pitch -18° (chosen to strengthen depth).
- Centered, settled Cover Flow entries move a separate annular vinyl mesh 45% of its diameter beyond the right sleeve edge. It retracts on scroll or deselection; reduced motion disables extraction.
- Use a transparent, readable offscreen Filament swap chain and composite validated RGBA frames as ordinary Compose artwork so Liquid Glass's recorded layers can see the rendered pixels. Never hide the real image just because a native frame was submitted. Pop ready renderables and retry invalid textures once with synchronous loading. Static frames are retained and animation readback capped to 30 FPS (20 in light mode) and 960/640/384 pixels; source textures retain 2048/1024/512 ceilings. Actual device performance and output orientation must be verified. No playback/decoder changes.
- Static photo sleeves are supported; existing video and procedural/live art remain unchanged unless explicitly migrated. Three-object shared scene and exact 20% neighbor exposure remain outstanding.


## Stable direct-artwork renderer (2026-12-30)

Device feedback: the offscreen Filament model sometimes showed gray surfaces and the flat fallback was visible before the 3D image. CI success did not prove texture output on a real phone. The default visible renderer now uses the shared Compose Canvas perspective path; experimental Filament source/dependency is retained but not selected automatically. This is a deliberate rendering-backend change, not a claim that the Filament texture fault is solved.

- The same real Coil painter is the face from the first visible image; it is not hidden or replaced after native rendering. No PNG, GLB generation, native swap chain, readback or secondary image load in this path.
- One 3D projection for the original connected band mesh, face, soft shadow and sliding vinyl. Band texture samples the original bitmap edges; Android 26–28 uses sampled edge colors instead of hardware drawVertices.
- Black vinyl uses a projected sweep highlight, detailed grooves and a label cropped from the same actual artwork. Selection controls extraction with a soft spring, respecting reduced motion. Non-record action cards do not extract.
- Common centered shelves, Top Picks, mood art, album/playlist/artist/video thumbnails, library actions and local-service cards use the same surface. Video playback itself is not replaced. Wider cards reserve room for the extended disc and overlap in the stack; ordinary row thumbnails remain unchanged.
- Sources consulted: https://github.com/google/filament/tree/main/android/samples ; https://github.com/google/filament/blob/main/libs/gltfio/README.md ; https://github.com/sceneview/sceneview ; https://github.com/coil-kt/coil/blob/main/coil-compose/README.md ; https://developer.android.com/reference/android/graphics/Matrix ; https://developer.android.com/reference/kotlin/androidx/compose/ui/graphics/Canvas ; https://developer.android.com/topic/performance/hardware-accel .
- No external code or new dependency copied. Perspective math and layout bounds have regression tests. Runtime visual verification, exact frame timing and live TextureView masks still require a device. This renderer approximates optical effects; it is not a full PBR implementation.

## Unified media cases

The standard Canvas renderer remains active. The experimental Filament backend is not used. Vinyl depth 18%; DVD width/height 0.71, depth/height 0.075. Normal-based lighting, layered contact shadows and optical-disc materials are approximations, not full PBR. Shared centered captions are composed outside overlapping cards. Animation uses Compose display-frame timing (no explicit 30 FPS limiter in the active path). Actual 60 FPS and visual quality require device profiling. References: Filament materials documentation (https://google.github.io/filament/Filament.html), Android hardware acceleration, Compose Canvas, and Coil. No external source copied.
