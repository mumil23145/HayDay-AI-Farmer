# Persistent semantic skill memory

## What is stored

The Android app can store learned semantic skills in its private internal files directory. The versioned archive retains:

- the skill's intent, goal predicate, preconditions, abstract steps, postconditions, and recovery guidance;
- semantic evidence snapshots before and after demonstrations;
- entity roles, confidence values, visual attributes, normalized observed regions, and scene relations;
- timestamps, verification status, and skill confidence.

No raw touch coordinates or gesture replay sequence is stored as an execution recipe.

## Reliability

The archive uses a versioned binary format with a magic header, bounded collection sizes, enum validation, and trailing-data checks. Writes go through a temporary file before replacing the previous archive. A corrupt or unsupported archive raises an explicit I/O error; the repository does not silently treat corrupt memory as an empty set of learned skills.

## Current scope

This adds a codec and Android private-storage repository. It does not yet connect the repository to the teaching dialogue lifecycle, and it does not automatically save a skill when a demonstration is verified. The next integration step must save only verified skills and load them at app startup. Draft or unverified skills must never be offered as learned capabilities.
