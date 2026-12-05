# Notices

Bocchi is a derivative of BitChord and is distributed under the GNU General
Public License, version 3. The original copyright notices and licence headers
in the source files are kept exactly as they were.

## Head-related impulse responses (8D audio)

`app/src/main/assets/spatial/kemar_hrtf.bin` is derived from the MIT Media
Lab's KEMAR head-related transfer function measurements.

> Bill Gardner and Keith Martin, "HRTF Measurements of a KEMAR Dummy-Head
> Microphone", MIT Media Lab Perceptual Computing Technical Report #280, May
> 1994.

The measurements are copyright 1994 by the MIT Media Laboratory and are
provided free with no restrictions on use, provided the authors are cited when
the data is used in any research or commercial application. That citation is
the paragraph above.

What was done to the data: 168 directions (seven elevations, twenty-four
azimuths) were taken from the published set, the first 256 samples of each ear's
response were kept, a common 40-sample propagation delay was trimmed from the
front, and the whole set was scaled by a single factor so a frontal source
arrives at unity. Relative levels between directions are untouched: they are
the interaural level difference the engine relies on.
