# Shared by the hooks in this folder. Loads the maintainer's private terms (names, address, phone,
# employer, and so on) from .git/info/private-terms: one term per line, # starts a comment. That
# file lives only in the local clone and is never committed, so the terms themselves never reach
# the repo. Matching is case-insensitive and whole-word.
#
# .git/info/private-terms-allow (optional, also local) lists exact strings that are approved even
# though they contain a term, such as the project's own repo URL: one per line, # starts a comment.
# Those strings are cut out of each line before it is checked, so the rest of the line still is.

private_terms_file="$(git rev-parse --git-dir)/info/private-terms"
private_allow_file="$(git rev-parse --git-dir)/info/private-terms-allow"

# Writes the active terms to the file named by $1. Returns 1 if there are none.
load_private_terms() {
    [ -f "$private_terms_file" ] || return 1
    sed -e 's/#.*//' -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//' -e '/^$/d' "$private_terms_file" > "$1"
    [ -s "$1" ]
}

# Prints the lines of stdin that contain a term from the file named by $1.
match_private_terms() {
    strip_allowed | grep -i -w -F -f "$1"
}

# Removes the approved strings from each line of stdin (case-insensitive).
strip_allowed() {
    if [ ! -f "$private_allow_file" ]; then
        cat
        return
    fi
    awk '
        NR == FNR {
            sub(/#.*/, ""); gsub(/^[ \t\r]+|[ \t\r]+$/, "")
            if ($0 != "") allow[++n] = tolower($0)
            next
        }
        {
            line = $0
            for (i = 1; i <= n; i++)
                while ((p = index(tolower(line), allow[i])) > 0)
                    line = substr(line, 1, p - 1) substr(line, p + length(allow[i]))
            print line
        }
    ' "$private_allow_file" -
}

private_terms_help() {
    echo "Remove them (use a placeholder such as 'First Last' or '123 Your St') and try again." >&2
    echo "Terms come from $private_terms_file." >&2
}
