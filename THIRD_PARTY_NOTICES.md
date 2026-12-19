# Third-party notices

NexaView is maintained as an independent downstream project. This file records
known sources and does not replace the license text shipped by each dependency.

## Upstream and referenced projects

- `cat3399/blbl`: historical upstream source. The upstream repository currently
  has no root `LICENSE`, `COPYING`, or `NOTICE` file in the checked branch.
  Upstream-derived code is therefore not covered by
  `LICENSE-MTGA-ORIGINAL.md` unless its original author has granted separate
  permission.
- `SocialSisterYi/bilibili-API-collect`: API documentation and reference
  material used during development.
- `xiaye13579/BBLL`: some interaction and TV layout ideas were studied during
  earlier development. NexaView does not claim ownership of that project.
- `bggRGjQaUbCoE/PiliPlus`: selected implementation ideas were studied during
  earlier development. NexaView does not claim ownership of that project.
- `debugly/ijkplayer`: Android player native library and related integration.

## Runtime dependencies

The Android application also includes or depends on AndroidX, Material
Components, Media3, OkHttp, Conscrypt, Kotlin coroutines, Protobuf, ZXing and
other packages. Their license notices are provided by the corresponding
artifacts and remain applicable to those artifacts.

When redistributing a build, preserve the license and notice files required by
the dependencies included in that build.
