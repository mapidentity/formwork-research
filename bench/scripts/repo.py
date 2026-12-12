"""Where the repository is: its root, two levels above this file's directory (bench/scripts/).

Every path the analysis scripts read or write is below it, so the repository can be checked out
anywhere and the scripts started from any directory."""
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
