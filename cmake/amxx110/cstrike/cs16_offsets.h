// Field offsets of the bundled ReGameDLL, computed for the ABI being built.
// AMXX gamedata offsets describe 32-bit x86 binaries and do not apply to ARM.
#ifndef CS16_OFFSETS_H
#define CS16_OFFSETS_H

#ifdef __cplusplus
extern "C" {
#endif

// Returns the byte offset of classname::member, or -1 when it is not in the table.
int cs16_offset(const char *classname, const char *member);

#ifdef __cplusplus
}
#endif

#endif // CS16_OFFSETS_H
