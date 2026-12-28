# Annotation checklist

For every screenshot:

- [ ] Record the original screenshot/session identifier.
- [ ] Draw one polygon per visible field; do not merge adjacent plots.
- [ ] Assign exactly one class: empty_plot, growing_wheat, or ripe_wheat.
- [ ] Exclude partially obscured or genuinely ambiguous fields from state labels.
- [ ] Do not label roads, buildings, decorations, buttons, or other UI as field instances.
- [ ] Keep polygons inside the visible field boundary.
- [ ] Check that polygons do not overlap neighbouring plots.
- [ ] Keep screenshots from one gameplay session in one data split.
- [ ] Review a random sample of labels before training.

Suggested first milestone: annotate a small, diverse pilot set and inspect the labels. Increase the dataset only after the class definitions are consistent.
