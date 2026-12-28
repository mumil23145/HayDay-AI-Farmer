# Supported farm command parsing

`FarmGoalParser` is a deterministic first-stage intent mapper for the field actions currently represented by `FarmDecisionEngine`.

It recognizes Arabic and English harvest/plant wording and maps supported requests to:
- harvest ripe wheat,
- plant wheat in empty fields,
- harvest ripe wheat then plant wheat in empty fields.

It asks for clarification when the operation or crop is missing. It does not parse shop sales, inventory quantities, prices, timers, or arbitrary natural-language instructions. It is not an AI language model and does not execute game actions. Requests outside its supported scope must not be silently treated as completed.
