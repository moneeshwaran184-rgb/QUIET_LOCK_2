package dev.quietlock

import org.junit.Assert.*
import org.junit.Test

class EmailVerificationTest {
 @Test fun removalIsBoundToOwnerWithoutRegistrationLoggingOrReset() {
  val session=EmailVerification("owner@example.org",{
   assertEquals("owner@example.org",it.email)
   assertEquals("register",it.purpose)
   assertFalse(it.record)
   CodeResult(if(it.action=="send")"sent" else "verified",id)
  },removal=true)
  assertNull(session.verify("000001").second)
  assertEquals("sent",session.send("other@example.org",true))
  assertEquals("owner@example.org",session.verify("000001").second)
  assertNull(session.verify("000001").second)
 }
 private val id="5bb7f981-9452-48bc-b30d-bccb549fa3a3"
 @Test fun onlyOriginalAddressCanRecover() {
  val session=EmailVerification("owner@example.org"){
   assertEquals("owner@example.org",it.email)
   assertEquals("reset",it.purpose)
   assertFalse(it.record)
   CodeResult(if(it.action=="send")"sent" else "verified",id)
  }
  assertEquals("sent",session.send("different@example.org",true))
  assertEquals("owner@example.org",session.verify("000001").second)
  assertNull(session.verify("000001").second)
 }
 @Test fun mismatchedOrExpiredTicketCannotReset() {
  val session=EmailVerification("owner@example.org") {
   when {
    it.action=="send"->CodeResult("sent",id)
    it.code=="123456"->CodeResult("verified","wrong-ticket")
    else->CodeResult("expired")
   }
  }
  assertNull(session.verify("123456").second)
  session.send("",false)
  assertNull(session.verify("123456").second)
  assertNull(session.verify("654321").second)
  assertFalse(session.pending)
 }
 @Test fun registrationAndResendKeepConsentAndRecipient() {
  val session=EmailVerification(null){
   assertEquals("register",it.purpose)
   assertTrue(it.record)
   assertEquals("me+test@example.org",it.email)
   CodeResult("sent",id)
  }
  assertEquals("sent",session.send(" Me+Test@Example.org ",true))
  assertEquals("sent",session.resend())
  assertEquals("m•••@example.org",session.masked)
 }
 @Test fun rejectMalformedInputLocally() {
  val session=EmailVerification(null){error("Unexpected network request")}
  for(address in listOf("","a@b","=foo@example.org","a@example.org\nb@example.org"))
   assertEquals("invalid",session.send(address,false))
 }
}
