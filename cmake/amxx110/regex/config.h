/* Build options of the PCRE 8.45 library used by the AMXX regex module. */
#define SUPPORT_PCRE8 1
#define SUPPORT_UTF 1
#define SUPPORT_UCP 1
#define LINK_SIZE 2
#define NEWLINE 10
#define PARENS_NEST_LIMIT 250
#define MATCH_LIMIT 10000000
/* Phone thread stacks are smaller than a desktop server's. */
#define MATCH_LIMIT_RECURSION 8000
/* The game thread has a small (Java) stack: keep match frames on the heap. */
#define NO_RECURSE 1
#define MAX_NAME_SIZE 32
#define MAX_NAME_COUNT 10000
#define POSIX_MALLOC_THRESHOLD 10
#define HAVE_MEMMOVE 1
#define HAVE_STRERROR 1
#define HAVE_STDINT_H 1
#define HAVE_INTTYPES_H 1
#define PCRE_STATIC 1
