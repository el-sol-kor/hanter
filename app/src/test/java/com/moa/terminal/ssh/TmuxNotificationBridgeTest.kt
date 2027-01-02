package com.moa.terminal.ssh

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TmuxNotificationBridgeTest {
    @Test
    fun buildsUniqueSanitizedFifoPaths() {
        val first = SshShellSession.buildTmuxBridgeFifoPath("host'1;rm", "aaa11111")
        val second = SshShellSession.buildTmuxBridgeFifoPath("host'1;rm", "bbb22222")
        assertNotEquals(first, second)
        assertTrue(first.startsWith("/tmp/hanter-agent-notify-"))
        assertTrue(first.endsWith(".fifo"))
        assertFalse(first.contains('\''))
        assertFalse(first.contains(';'))
        assertFalse(first.contains(' '))
    }

    @Test
    fun bridgeCommandUsesLowercaseOAndAvoidsRaceOrProcessLeak() {
        val fifo = SshShellSession.buildTmuxBridgeFifoPath("abc12345", "deadbeef")
        val cmd = SshShellSession.buildTmuxBridgeCommand("work'bad", fifo)

        assertTrue(cmd.startsWith("/bin/sh -c '"))
        assertTrue(cmd.contains("tmux pipe-pane -o -t \"\$p\""))
        assertFalse(cmd.contains("pipe-pane -O"))
        assertTrue(cmd.contains("#{pane_id} #{pane_pipe}"))
        assertTrue(cmd.contains("[ \"\$piped\" != \"1\" ]"))
        assertTrue(cmd.contains("[ -p \$f ] && exec cat > \$f"))
        assertFalse(cmd.contains("\"cat > "))

        val mkfifoIdx = cmd.indexOf("mkfifo \"\$f\"")
        val rwFdIdx = cmd.indexOf("exec 3<>\"\$f\"")
        val pipePaneIdx = cmd.indexOf("tmux pipe-pane -o")
        assertTrue(mkfifoIdx in 0 until rwFdIdx)
        assertTrue(rwFdIdx in 0 until pipePaneIdx)

        assertTrue(cmd.contains("cleanup()"))
        assertTrue(cmd.contains("trap \"cleanup\" EXIT"))
        assertTrue(cmd.contains("tmux pipe-pane -t \"\$p\""))
        assertTrue(cmd.contains("rm -f \"\$f\" \"\$pf\""))
        assertTrue(cmd.contains("IFS= read -r _stop"))
        assertTrue(cmd.endsWith("' _ 'work_bad' '$fifo'"))
    }

    @Test
    fun discoversOnlyTheAttachedTmuxClientNearestThisTerminal() {
        val cmd = SshShellSession.buildTmuxClientDiscoveryCommand(114, 20)

        assertTrue(cmd.contains("tmux list-clients -F '#{client_width}|#{client_height}|#{client_session}|#{client_activity}'"))
        assertTrue(cmd.contains("awk -F'|' -v w=114 -v h=20"))
        assertTrue(cmd.contains("d=dx*dx+dy*dy"))
        assertTrue(cmd.contains("d<best || (d==best && \$4+0>age)"))
        assertFalse(cmd.contains("list-panes"))
    }
}
