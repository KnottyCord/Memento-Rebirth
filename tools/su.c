// su for the Memento Rebirth frame (Android 4.4, Amlogic T868).
//
// KitKat's adbd strips every capability except setuid/setgid from its children, so a plain
// setuid su gives uid 0 without the power to mount, read the kernel log, etc. Instead, a root
// daemon started at boot (with full capabilities) runs commands for its clients; the client
// hands over its stdin/stdout/stderr through the socket.
//
//   su --daemon     start the root daemon (once, from the boot script)
//   su              interactive root shell
//   su -c cmd ...   run cmd as root (remaining args are joined with spaces)
//
// Only root (uid 0) and the adb shell user (uid 2000) are served. Apps are refused.
// ponytail: no per-app grant UI; widen allowed() if an app ever needs root.
#define _GNU_SOURCE
#include <fcntl.h>
#include <signal.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <unistd.h>

#define SOCK_NAME "rebirth_su"
#define MAX_CMD 65536
#define SH "/system/bin/sh"

static int allowed(uid_t u) { return u == 0 || u == 2000; }

static socklen_t sock_addr(struct sockaddr_un *a) {
    memset(a, 0, sizeof *a);
    a->sun_family = AF_UNIX;                       // abstract socket: no file, no label needed
    memcpy(a->sun_path + 1, SOCK_NAME, strlen(SOCK_NAME));
    return offsetof(struct sockaddr_un, sun_path) + 1 + strlen(SOCK_NAME);
}

static int io_all(int fd, void *buf, size_t n, int wr) {
    char *p = buf;
    while (n) {
        ssize_t r = wr ? write(fd, p, n) : read(fd, p, n);
        if (r <= 0) return -1;
        p += r; n -= r;
    }
    return 0;
}

static void exec_shell(const char *cmd) {
    setenv("PATH", "/sbin:/vendor/bin:/system/sbin:/system/bin:/system/xbin", 1);
    if (*cmd) execl(SH, "sh", "-c", cmd, (char *)0);
    else execl(SH, "sh", (char *)0);
    _exit(127);
}

static void serve(int c) {
    struct ucred cr;
    socklen_t cl = sizeof cr;
    if (getsockopt(c, SOL_SOCKET, SO_PEERCRED, &cr, &cl) || !allowed(cr.uid)) return;

    int fds[3];
    uint32_t len;
    char cbuf[CMSG_SPACE(sizeof fds)];
    struct iovec iov = { &len, sizeof len };
    struct msghdr m = { 0 };
    m.msg_iov = &iov; m.msg_iovlen = 1;
    m.msg_control = cbuf; m.msg_controllen = sizeof cbuf;
    if (recvmsg(c, &m, 0) != sizeof len) return;
    struct cmsghdr *h = CMSG_FIRSTHDR(&m);
    if (!h || h->cmsg_type != SCM_RIGHTS || h->cmsg_len != CMSG_LEN(sizeof fds)) return;
    memcpy(fds, CMSG_DATA(h), sizeof fds);
    if (len > MAX_CMD) return;

    char *cmd = calloc(1, len + 1);
    if (!cmd || io_all(c, cmd, len, 0)) return;

    pid_t p = fork();
    if (p == 0) {
        close(c);
        setsid();
        for (int i = 0; i < 3; i++) dup2(fds[i], i);
        if (!len && isatty(0)) ioctl(0, TIOCSCTTY, 1);   // interactive: Ctrl+C reaches the root shell
        signal(SIGPIPE, SIG_DFL);
        exec_shell(cmd);
    }
    for (int i = 0; i < 3; i++) close(fds[i]);
    int st = 0, code = 1;
    if (p > 0 && waitpid(p, &st, 0) == p)
        code = WIFEXITED(st) ? WEXITSTATUS(st) : 128 + WTERMSIG(st);
    io_all(c, &code, sizeof code, 1);
}

static int run_daemon(void) {
    struct sockaddr_un a;
    socklen_t al = sock_addr(&a);
    int s = socket(AF_UNIX, SOCK_STREAM, 0);
    if (s < 0 || bind(s, (struct sockaddr *)&a, al) || listen(s, 8)) {
        perror("su --daemon");                      // EADDRINUSE = already running
        return 1;
    }
    if (fork()) return 0;                           // let the boot script carry on
    setsid();
    int dn = open("/dev/null", O_RDWR);
    for (int i = 0; i < 3; i++) dup2(dn, i);
    signal(SIGPIPE, SIG_IGN);
    signal(SIGCHLD, SIG_IGN);                       // handlers are reaped automatically
    for (;;) {
        int c = accept(s, 0, 0);
        if (c < 0) continue;
        if (fork() == 0) {
            close(s);
            signal(SIGCHLD, SIG_DFL);               // the handler waits for its own shell
            serve(c);
            _exit(0);
        }
        close(c);
    }
}

static int run_client(const char *cmd) {
    struct sockaddr_un a;
    socklen_t al = sock_addr(&a);
    int s = socket(AF_UNIX, SOCK_STREAM, 0);
    if (s < 0 || connect(s, (struct sockaddr *)&a, al)) {
        if (getuid() == 0) exec_shell(cmd);         // already full root (serial console): just run it
        fputs("su: root daemon not running (start it as root with: su --daemon)\n", stderr);
        return 1;
    }
    uint32_t len = strlen(cmd);
    int fds[3] = { 0, 1, 2 };
    char cbuf[CMSG_SPACE(sizeof fds)];
    memset(cbuf, 0, sizeof cbuf);
    struct iovec iov = { &len, sizeof len };
    struct msghdr m = { 0 };
    m.msg_iov = &iov; m.msg_iovlen = 1;
    m.msg_control = cbuf; m.msg_controllen = sizeof cbuf;
    struct cmsghdr *h = CMSG_FIRSTHDR(&m);
    h->cmsg_level = SOL_SOCKET; h->cmsg_type = SCM_RIGHTS; h->cmsg_len = CMSG_LEN(sizeof fds);
    memcpy(CMSG_DATA(h), fds, sizeof fds);
    if (sendmsg(s, &m, 0) != sizeof len || io_all(s, (void *)cmd, len, 1)) { perror("su"); return 1; }

    signal(SIGINT, SIG_IGN);                        // keystrokes belong to the root shell now
    signal(SIGQUIT, SIG_IGN);
    signal(SIGTSTP, SIG_IGN);
    int code = 1;
    io_all(s, &code, sizeof code, 0);
    return code;
}

int main(int argc, char **argv) {
    if (argc > 1 && !strcmp(argv[1], "--daemon"))
        return getuid() == 0 ? run_daemon() : 1;
    if (!allowed(getuid())) { fputs("su: not allowed\n", stderr); return 1; }

    static char cmd[MAX_CMD];
    if (argc > 2 && !strcmp(argv[1], "-c")) {
        for (int i = 2; i < argc; i++) {
            if (strlen(cmd) + strlen(argv[i]) + 2 > sizeof cmd) { fputs("su: command too long\n", stderr); return 1; }
            if (i > 2) strcat(cmd, " ");
            strcat(cmd, argv[i]);
        }
    }
    return run_client(cmd);
}
