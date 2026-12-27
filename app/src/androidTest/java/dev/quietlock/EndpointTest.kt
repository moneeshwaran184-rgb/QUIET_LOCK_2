package dev.quietlock

import org.junit.Assert.assertEquals
import org.junit.Test

class EndpointTest {
 @Test fun verifyNonexistentTicketWithoutSendingMail() {
  val probe=CodeRequest("verify","probe@example.invalid","reset",id="not-issued",code="000000")
  assertEquals("expired",EmailTransport.post(probe).status)
 }
}
