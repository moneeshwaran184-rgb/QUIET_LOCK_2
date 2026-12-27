package dev.quietlock

import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

data class CodeRequest(val action:String, val email:String, val purpose:String,
                       val record:Boolean=false, val id:String="", val code:String="")
data class CodeResult(val status:String, val id:String="")

// Only registration accepts an address. A reset always uses the original local binding.
class EmailVerification(private val registered:String?, private val post:(CodeRequest)->CodeResult,
                        val removal:Boolean) {
 constructor(registered:String?, post:(CodeRequest)->CodeResult):this(registered,post,false)
 // The deployed script's "register" operation verifies email ownership. A removal
 // challenge has a fixed destination, never records a row and never authorizes a PIN reset.
 init { require(!removal || !registered.isNullOrBlank()) }
 private val purpose=if(registered==null || removal) "register" else "reset"
 private var recipient=""
 private var challenge=""
 private var logRegistration=false
 val pending get()=challenge.isNotEmpty()
 val masked get()=(registered ?: recipient).let {
  if(it.isEmpty()) "" else it.take(1)+"•••@"+it.substringAfter('@')
 }

 fun send(input:String, record:Boolean):String {
  val email=registered ?: input.trim().lowercase(Locale.ROOT)
  if(email.length>254 || !email.matches(Regex("[a-z0-9][a-z0-9._%+'-]{0,63}@[a-z0-9-]+(?:[.][a-z0-9-]+)+"))) return "invalid"
  val result=post(CodeRequest("send",email,purpose,registered==null && record))
  if(result.status!="sent") return "send_"+result.status
  if(!result.id.matches(Regex("[a-fA-F0-9-]{36}"))) return "unavailable"
  recipient=email
  logRegistration=record
  challenge=result.id
  return "sent"
 }
 fun resend():String = send(recipient,logRegistration)

 fun verify(code:String):Pair<String,String?> {
  if(!pending || !code.matches(Regex("[0-9]{6}"))) return "wrong" to null
  val reply=post(CodeRequest("verify",recipient,purpose,id=challenge,code=code))
  if(reply.status=="verified" && reply.id==challenge){
   challenge=""
   return "verified" to recipient
  }
  if(reply.status=="expired") challenge=""
  return reply.status to null
 }
}

object EmailTransport {
 fun post(req:CodeRequest):CodeResult {
  val payload=JSONObject().put("action",req.action).put("purpose",req.purpose)
   .put("email",req.email).put("record",req.record).put("id",req.id).put("code",req.code)
   .toString().toByteArray()
  val url=URL(BuildConfig.OTP_URL)
  require(url.protocol=="https" && url.host=="script.google.com" && url.path.endsWith("/exec"))
  return request(url,payload)
 }
 private fun request(url:URL, body:ByteArray?):CodeResult {
  val conn=url.openConnection() as HttpsURLConnection
  try {
   conn.instanceFollowRedirects=false
   conn.connectTimeout=12000
   conn.readTimeout=25000
   conn.useCaches=false
   if(body!=null){
    conn.requestMethod="POST"
    conn.doOutput=true
    conn.setRequestProperty("Content-Type","application/json; charset=utf-8")
    conn.setFixedLengthStreamingMode(body.size)
    conn.outputStream.use { it.write(body) }
   }
   val status=conn.responseCode
   if(body!=null && (status==302 || status==303)){
    // Apps Script ContentService returns a single-use URL. Never forward POST data.
    val dest=URL(conn.getHeaderField("Location"))
    require(dest.protocol=="https" && dest.host=="script.googleusercontent.com" &&
     dest.userInfo==null && dest.port in listOf(-1,443))
    return request(dest,null)
   }
   check(status==200 && conn.contentType.orEmpty().startsWith("application/json"))
   val result=JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
   return CodeResult(result.getString("status"),result.optString("id"))
  } finally {conn.disconnect()}
 }
}
