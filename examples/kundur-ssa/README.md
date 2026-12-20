# Small-signal stability analysis: Kundur two-area system

A ready-to-run case that computes the eigenvalues, damping ratios,
participation factors and mode shapes of the Kundur two-area benchmark, with
and without its power system stabilisers. The engine does the analysis itself;
nothing external is invoked.

The Analysis tab's **Run small-signal stability analysis** button runs the
analysis that this example's `eig.dst` triggers: it writes an equivalent
disturbance, runs the bundled engine, and then opens the results. It reports
rather than failing silently if the analysis refused.

## What to do

Run the case from the STEPSS window or from Python.

### From the STEPSS window

1. Load `lf.dat`, `dyn.dat` and `solveroptions.dat` as system data, and
   `obs.dat` as the observables. You do not need to supply `eig.dst`: the
   button writes its own disturbance, naming the output files after the
   **Results basename** field on the Analysis tab.
2. Optionally press **Select results directory** on the Analysis tab and point
   it where you want the three results files copied. Leave it unset and they
   stay in the tool's working directory.
3. Leave **Analysis time t [s]** at its default to linearise about the initial
   operating point, which is what this example is about. A larger value runs
   the simulation to that time with no events first and linearises there
   instead, which is useful when the initialisation has a slow transient to
   settle. This case starts in steady state, so both give the same spectrum.
4. Press **Run small-signal stability analysis**.
5. A results window opens on the run. It lists the modes with their damping
   ratios and frequencies, and for the mode you select shows the participation
   factors, a mode-shape dial and an s-plane. Its header names the directory
   the files were read from. Both plots save as SVG.
6. **Save dynamic Jacobian...** becomes available once that run succeeds. The
   same run dumped the Jacobian, from a `JAC` record at the same instant as
   the `EIG` record, so what it saves is the matrix the analysis reduced
   rather than one a separate run might have taken from an edited case or a
   different time. It writes `<basename>_eqs.dat`, `_var.dat`, `_val.dat` and
   `_struc.dat` into a directory you pick. They are not copied out
   automatically, because they are much larger than the results files and most
   runs do not need them.

Swap `dyn.dat` for `dyn_noPSS.dat` and repeat to get the unstable variant.
Change the basename between runs and both sets can live in one directory.

Each run opens its own results window and leaves the ones already up alone, so
running the stabilised and unstabilised cases one after the other puts the two
spectra side by side. Each window holds the results it was opened on, so the
second run overwriting the files on disk does not disturb the first window.

To come back to a run in a later session, **Save dynamic Jacobian...** writes it
as an archive and **Load dynamic Jacobian...** opens it again, in a window of
its own like any other. The archive is the way back: results sitting loose in a
directory, such as those from a Python run, are not something the interface
opens.

### From Python

With the `stepss` package installed, run this from the example directory. It
analyses both variants, each under its own basename, so the two sets of results
files live side by side:

```python
import stepss
from stepss import ssa

for dyn, basename in [('dyn.dat', 'ssa'), ('dyn_noPSS.dat', 'ssa_noPSS')]:
    case = stepss.cfg()
    case.addData('lf.dat')
    case.addData(dyn)
    case.addData('solveroptions.dat')
    case.addObs('obs.dat')
    case.addTrj('obs.trj')
    res = ssa.run(case, basename=basename)
    res.electromechanical().table()
```

`ssa.run` writes its own disturbance, so `eig.dst` is not needed here. See the
[`stepss.ssa` reference](https://stepss.sps-lab.org/python/api-reference/#stepssssa-small-signal-stability-analysis)
for the filters and plots of the results it returns.

## What to expect

Each run succeeds and writes three files:

| File | Contents |
|---|---|
| `ssa_modes.dat` | One line per mode: index, real and imaginary parts, damping ratio, frequency in Hz and a simplicity flag |
| `ssa_pf.dat` | Participation factors, one line per mode and state, with the family, device and variable name inlined |
| `ssa_ms.dat` | Mode shapes: magnitude and angle of each machine's rotor speed |

The headline result, which you can read straight out of `ssa_modes.dat`:

| | inter-area mode | area 1 local | area 2 local |
|---|---|---|---|
| **`dyn_noPSS.dat`** | 0.6246 Hz, zeta = **-0.0233** | 1.085 Hz, zeta = 0.099 | 1.116 Hz, zeta = 0.097 |
| **`dyn.dat`** | 0.6237 Hz, zeta = **+0.1087** | 1.242 Hz, zeta = 0.288 | 1.295 Hz, zeta = 0.287 |

**The sign of the inter-area damping ratio flips with the stabilisers.**
Negative damping means the 0.62 Hz oscillation between the two areas grows
rather than decays, so without the PSS this operating point is small-signal
unstable. This reproduces Kundur, *Power System Stability and Control*,
Example 12.6.

To find the inter-area mode by eye, look in `ssa_modes.dat` for the line whose
frequency column is near 0.62 and whose imaginary part is positive. Its damping
ratio is the fourth column.

The participation factors show which machines take part. The Python loop above
writes those of the unstabilised case to `ssa_noPSS_pf.dat`, with each mode's
factors scaled so that the largest is 1. G1 and G2 dominate the 1.085 Hz mode
and G3 and G4 the 1.116 Hz mode; the other area's machines are listed too, with
factors of at most 0.042. All four machines take part in the inter-area mode.
The file holds every factor above `$PF_THRES`, 0.001 by default. From Python,
`res.participation(mode)` returns only factors of at least 0.05, which here
leaves the two machines of one area for each local mode; pass `floor=0` for
everything in the file.

## Reading the simplicity flag

The last column of `ssa_modes.dat` is 1 when the eigenvalue is simple and 0 when
it is degenerate, meaning another mode shares the same eigenvalue.

**Do not read participation factors or mode shapes for a mode flagged 0.**
Identical machine models with identical parameters produce identical poles, and
20 of this system's 70 modes are degenerate without the PSS. In a degenerate
eigenspace the individual eigenvectors are not unique, so those rows are
basis-dependent: real numbers that mean nothing physically and that would come
out differently on another machine. All the electromechanical modes in the table
above are simple, so they are safe to interpret.

## If nothing is produced

No setting is required with the bundled engine. It analyses the case under
either reference frame, `$OMEGA_REF SYN` or the default `COI`, and the two give
one spectrum. `solveroptions.dat` sets `SYN` because an engine older than 3.88
refuses the analysis under `COI`.

**Run small-signal stability analysis** adds one extra data file, read after
your own, with `$SCHEME DE` and, for an engine older than 3.88, `$OMEGA_REF
SYN`. Your solver settings are left untouched for the next time-domain run.
`ssa.run` in Python adds the same kind of file, carrying `$SCHEME DE` only, and
leaves the reference frame to the case.

When the analysis itself refuses, the run ends with code **78** and the log
gives the reason; from Python, `ssa.run` raises a `RAMSESError` that reads
"failed with the flag 78". A case that does not load, such as one naming a model
the engine no longer has, stops before the analysis, and `ssa.run` then reports
flag -1. A run that produced nothing and ended with 0 is a different problem,
most likely an engine predating the `EIG` disturbance. The bundled engine is
pinned by `ramses.version` in `versions.properties` and carries it; an engine
you supplied yourself may not, and one that lacks `EIG` accepts the disturbance
and writes no results files. The STEPSS status bar shows the engine in use and
its version; from Python, `stepss.__ramses_version__` gives the bundled engine's
version.

Systems above `$EIG_MAX_STATES` states (default 5000) are also refused, with a
message naming the limit. That is a deliberate ceiling: the reduced state matrix
is solved densely, which stops being practical at that size.

## Files

| File | Purpose |
|---|---|
| `lf.dat` | Power flow: buses, lines, transformers, operating point |
| `dyn.dat` | Dynamic data: ST1C exciters, IEEEG1 governors and PSS1A stabilisers enabled (`KS = 20.0`) |
| `dyn_noPSS.dat` | Identical except `KS = 0.0` on all four PSS1A stabilisers |
| `solveroptions.dat` | Solver settings, including `$OMEGA_REF SYN` for engines older than 3.88 |
| `obs.dat` | Observables selection |
| `eig.dst` | Triggers the analysis at t = 0.001 s and stops at 0.010 s |

The two variants differ in exactly one parameter, the PSS1A gain `KS` on all
four machines, so any difference in the results is attributable to the
stabilisers alone.

## Attribution

The Kundur data files are copied from
[SPS-L/stepss-test-systems](https://github.com/SPS-L/stepss-test-systems)
(Apache-2.0, `LICENSE` included here). The RAMSES implementation of the system
data is by Dr. Thierry Van Cutsem, University of Liege, 2024. Please cite the
original source of the system data:

> P. Kundur, *Power System Stability and Control*, McGraw-Hill, 1994
> (two-area system, Example 12.6).
