#include <stdio.h>

/// @requirements("QVLX-SRS-036", classification = "C")
static void report_ready(void) {
    puts("engine ready");
}

int main(void) {
    report_ready();
    return 0;
}
