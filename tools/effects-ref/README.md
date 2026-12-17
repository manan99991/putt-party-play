# Effects reference engine (off-device proof)

Runnable, made-up-media reference implementations of the new Video Studio effects, with real-output
tests that assert the **actual output** (a real MP4 is produced, the right size/shape, the clip
really lands on the billboard, the person is really composited into the scene and really moves).

They exist so each effect's algorithm is proven *before* the Swift/Kotlin port and can't silently
regress to junky filler. Nothing here touches a real person's media — every input is drawn from
shapes and noise.

| reference | proves | on-device code it mirrors |
|-----------|--------|---------------------------|
| `billboard.py` | the clip fits a tilted billboard panel in perspective, with screen glow + light spill | `ios/HandyTools/Engines/BillboardFX.swift` (`CIPerspectiveTransform`) |
| `putmein.py` | the person is dropped into a moving scene (`ai_tokyo`, `ai_beach`) with light-wrap, contact shadow, ambient occlusion and a per-look colour grade — immersed, not pasted | `VideoFX.backdrop` cases + the light-wrap in `VideoFX.frame` |
| `funny_look.py` | every Funny-Moments beat is a real visual transform (push-in + recoil, awkward pull-back, double drum punch, squash), not a sound on a static freeze | `FunnyMoment.look` |
| `test_effects.py` | all of the above + multi-format aspect fit (TikTok/Reels/Shorts 9:16, feed 4:5, 16:9, 1:1) | `SocialPost` platform sizes |

## Run

```
python3 -I tools/effects-ref/gen_testdata.py     # optional: writes sample frames to /home/claude/efx-out
python3 -I tools/effects-ref/test_effects.py      # all assertions; exit 0 = pass
```

Keep each `*.py` in step with the Swift/Kotlin it mirrors — if the engine changes, change the
reference and re-run, the same way `scratchpad/clap/swifttests.py` mirrors the clap detector.
