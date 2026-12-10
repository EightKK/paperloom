package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** ジョブの状態。IPP の値と、終わったかどうかの判断。 */
class JobStateTest {

  @Test
  void IPP_の_job_state_の値() {
    // RFC 8011 5.3.7 の値。プリンタの応答の読み取りに使うので、すべてを突き合わせる。
    Map<JobState, Integer> codes = new HashMap<>();
    for (JobState state : JobState.values()) {
      codes.put(state, state.code());
      assertEquals(Optional.of(state), JobState.ofCode(state.code()));
    }
    assertEquals(
        Map.of(
            JobState.PENDING, 3,
            JobState.PENDING_HELD, 4,
            JobState.PROCESSING, 5,
            JobState.PROCESSING_STOPPED, 6,
            JobState.CANCELED, 7,
            JobState.ABORTED, 8,
            JobState.COMPLETED, 9),
        codes);
    assertEquals(Optional.empty(), JobState.ofCode(10));
  }

  @Test
  void 終わったのは取り消し_中止_完了だけ() {
    Map<JobState, Boolean> finished = new HashMap<>();
    for (JobState state : JobState.values()) {
      finished.put(state, state.isFinished());
    }
    assertEquals(
        Map.of(
            JobState.PENDING, false,
            JobState.PENDING_HELD, false,
            JobState.PROCESSING, false,
            JobState.PROCESSING_STOPPED, false,
            JobState.CANCELED, true,
            JobState.ABORTED, true,
            JobState.COMPLETED, true),
        finished);
  }
}
