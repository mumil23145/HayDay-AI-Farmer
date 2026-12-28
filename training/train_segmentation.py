#!/usr/bin/env python3
"""Compatibility entry point; the maintained trainer is training/train.py.

Keep this filename for existing commands, but route all training through the
single canonical implementation so dataset checks, defaults, and export policy
do not diverge between two scripts.
"""
from train import main


if __name__ == "__main__":
    main()
