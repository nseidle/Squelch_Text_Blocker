# Shared by the hooks in this folder. Loads the maintainer's private terms (names, address, phone,
# employer, and so on) from .git/info/private-terms: one term per line, # starts a comment. That
# file lives only in the local clone and is never committed, so the terms themselves never reach
# the repo. Matching is case-insensitive and whole-word.

private_terms_file="$(git rev-parse --git-dir)/info/private-terms"

# Writes the active terms to the file named by $1. Returns 1 if there are none.
load_private_terms() {
    [ -f "$private_terms_file" ] || return 1
    sed -e 's/#.*//' -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//' -e '/^$/d' "$private_terms_file" > "$1"
    [ -s "$1" ]
}

# Prints the lines of stdin that contain a term from the file named by $1.
match_private_terms() {
    grep -i -w -F -f "$1"
}

private_terms_help() {
    echo "Remove them (use a placeholder such as 'First Last' or '123 Your St') and try again." >&2
    echo "Terms come from $private_terms_file." >&2
}
