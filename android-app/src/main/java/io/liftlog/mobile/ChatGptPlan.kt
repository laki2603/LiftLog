package io.liftlog.mobile

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.crypto.RSASSAVerifier
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jwt.SignedJWT
import io.liftlog.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.*
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The public, locally run Sign in with ChatGPT plan-usage flow. No API key, cookies or password collection. */
data class ChatGptAccount(val clientId:String,val email:String,val connected:Boolean) {
    val label:String get()=email+" · "+clientId.takeLast(6)
}
data class PlanModel(val slug:String,val label:String)
interface PlanConnection {
    fun accounts():List<ChatGptAccount>
    fun selected():ChatGptAccount?
    fun select(clientId:String)
    suspend fun signIn(clientId:String?,openBrowser:(String)->Unit):ChatGptAccount
    fun signOut():Boolean
    fun models():List<PlanModel>
    fun reportProvider(model:String):AiProvider
    val hasPendingRegistration:Boolean
}
private const val AUTH="https://auth.openai.com"
private const val API="https://api.openai.com/v1"
private const val DIRECT="chatgpt.tokens.use.direct"
private const val CALLBACK="/auth/callback"
private val scopes="openid profile email offline_access resource.invoke "+DIRECT

/** Local encrypted credential record, separate for each issued client ID. */
private class PlanVault(context:Context) {
    private val p=context.getSharedPreferences("chatgpt_plan",Context.MODE_PRIVATE)
    private val alias="liftlog_chatgpt_plan_v2"
    private fun key():SecretKey{
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?.let{return it}
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    val host:String get()=p.getString("host",null)?:("urn:uuid:"+UUID.randomUUID()).also{
        check(p.edit().putString("host",it).commit()){ "Could not save the installation ID" }
    }
    fun read():JSONObject {
        val encoded=p.getString("encrypted",null)?:return JSONObject().put("profiles",JSONObject())
        return try {
            val raw=Base64.decode(encoded,Base64.NO_WRAP)
            val c=Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,raw.copyOfRange(0,12)))
            JSONObject(String(c.doFinal(raw.copyOfRange(12,raw.size)),Charsets.UTF_8))
        }catch(_:Exception){
            throw IllegalStateException("ChatGPT connection storage is unavailable. Disconnect LiftLog in ChatGPT settings.")
        }
    }
    fun save(value:JSONObject){
        val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key())
        val bytes=c.doFinal(value.toString().toByteArray(Charsets.UTF_8))
        check(p.edit().putString("encrypted",Base64.encodeToString(c.iv+bytes,Base64.NO_WRAP)).commit()){"Could not save ChatGPT connection securely"}
    }
}
private fun randomToken()=Base64.encodeToString(ByteArray(32).also{SecureRandom().nextBytes(it)},Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
private fun form(values:Map<String,String>)=values.entries.joinToString("&"){URLEncoder.encode(it.key,"UTF-8")+"="+URLEncoder.encode(it.value,"UTF-8")}
private fun same(a:String,b:String)=MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8),b.toByteArray(Charsets.UTF_8))
private fun granted(s:String)=s.split(Regex("\\s+")).contains(DIRECT)
private fun validClient(s:String)=s.length in 8..200&&s!="dynamic_agent_client"&&s.all{it.isLetterOrDigit()||it=='_'||it=='-'}

private class PlanHttp {
    fun json(url:String,token:String?=null,body:String?=null,contentType:String="application/json"):JSONObject =
        JSONObject(request(url,token,body,contentType){bounded(it,2_000_000)})
    fun revoke(url:String,body:String){request(url,null,body,"application/x-www-form-urlencoded"){bounded(it,4096)}}
    fun stream(url:String,token:String,body:String):String = request(url,token,body,"application/json"){input->
        // Consume all data through the terminal event. A partial answer is never saved.
        val out=StringBuilder();var completed=false;var event=StringBuilder()
        input.bufferedReader().use{reader->
            fun consume(){
                if(event.isEmpty())return
                val obj=JSONObject(event.toString());event=StringBuilder()
                when(obj.optString("type")){
                    "response.output_text.delta"->{out.append(obj.optString("delta"));require(out.length<=80_000){"AI response too large"}}
                    "response.completed"->completed=true
                    "response.failed","response.incomplete","error"->{
                        val code=obj.optJSONObject("response")?.optJSONObject("error")?.optString("code")?:obj.optString("code")
                        if(code.startsWith("subscription_sharing_usage"))throw IllegalStateException("ChatGPT usage limit reached. Review Manage usage.")
                        throw IllegalStateException("ChatGPT response did not complete. Try again or use offline analysis.")
                    }
                }
            }
            while(true){
                val line=reader.readLine()?:break
                require(line.length<=1_000_000){"AI stream too large"}
                if(line.isBlank()){consume();if(completed)break}
                else if(line.startsWith("data:")){
                    val d=line.substring(5).trimStart()
                    if(d!="[DONE]"){if(event.isNotEmpty())event.append('\n');event.append(d);require(event.length<=1_000_000){"AI event too large"}}
                }
            }
            if(!completed)consume()
        }
        check(completed&&out.isNotBlank()){"ChatGPT stream ended without a complete report"}
        out.toString()
    }
    private fun <T> request(url:String,token:String?,body:String?,contentType:String,read:(InputStream)->T):T {
        val uri=URI(url)
        require(uri.scheme=="https"&&uri.userInfo==null&&uri.port==-1&&uri.host in setOf("auth.openai.com","api.openai.com")){"Unexpected AI endpoint"}
        val c=uri.toURL().openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects=false;c.connectTimeout=15_000;c.readTimeout=120_000
            c.requestMethod=if(body==null)"GET" else "POST"
            c.setRequestProperty("Accept","application/json, text/event-stream")
            token?.let{c.setRequestProperty("Authorization","Bearer $it")}
            if(body!=null){
                c.doOutput=true;c.setRequestProperty("Content-Type",contentType)
                c.outputStream.use{it.write(body.toByteArray(Charsets.UTF_8))}
            }
            val status=c.responseCode
            if(status !in 200..299)throw IllegalStateException(when(status){
                401,403->"ChatGPT connection or plan permission unavailable. Connect again."
                429->"ChatGPT usage limit reached. Review Manage usage."
                else->"ChatGPT request failed (HTTP $status). No paid fallback."
            })
            return c.inputStream.use(read)
        }finally{c.disconnect()}
    }
    private fun bounded(input:InputStream,limit:Int):String=input.bufferedReader().use{r->
        val result=StringBuilder();val buf=CharArray(4096)
        while(true){val n=r.read(buf);if(n<0)break;result.append(buf,0,n);require(result.length<=limit){"AI response too large"}}
        result.toString()
    }
}

/** Bind only to 127.0.0.1, verify one-time state, and never publish callback credentials. */
private class LocalCallback : AutoCloseable {
    private val server=ServerSocket(0,4,InetAddress.getByName("127.0.0.1"))
    val redirect="http://127.0.0.1:"+server.localPort+CALLBACK
    fun await(state:String):Map<String,String>{
        val deadline=android.os.SystemClock.elapsedRealtime()+180_000
        while(android.os.SystemClock.elapsedRealtime()<deadline){
            server.soTimeout=(deadline-android.os.SystemClock.elapsedRealtime()).coerceIn(1,180_000).toInt()
            server.accept().use{socket->
                socket.soTimeout=5000
                val line=try{
                    val b=StringBuilder();val input=socket.getInputStream()
                    while(b.length<16_384){val v=input.read();if(v<0||v==10)break;if(v!=13)b.append(v.toChar())}
                    b.toString()
                }catch(_:Exception){""}
                val request=line.split(" ")
                val params=try{
                    require(request.size==3&&request[0]=="GET"&&request[1].startsWith(CALLBACK+"?"))
                    val uri=URI(request[1]);require(uri.path==CALLBACK)
                    val m=linkedMapOf<String,String>()
                    uri.rawQuery.split('&').forEach{part->
                        val kv=part.split('=',limit=2);require(kv.size==2)
                        val k=URLDecoder.decode(kv[0],"UTF-8");require(!m.containsKey(k))
                        m[k]=URLDecoder.decode(kv[1],"UTF-8")
                    }
                    require(same(m["state"]?:"",state));m
                }catch(_:Exception){null}
                val message=if(params==null)"Invalid callback." else "Return to LiftLog to finish connecting."
                val body="<!doctype html><meta charset=utf-8><title>LiftLog</title><p>"+message+"</p>"
                val payload=body.toByteArray(Charsets.UTF_8)
                try{socket.getOutputStream().apply{
                    write(("HTTP/1.1 "+(if(params!=null)"200 OK" else "400 Bad Request")+"\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\nContent-Length: "+payload.size+"\r\n\r\n").toByteArray(Charsets.UTF_8))
                    write(payload);flush()
                }}catch(_:Exception){}
                if(params!=null)return params
            }
        }
        error("Sign-in timed out. Return to LiftLog and try again.")
    }
    override fun close(){server.close()}
}

/** Verifies signed claims using the official issuer's fixed HTTPS JWKS endpoint, not a key from the token. */
internal object PlanIdToken {
    fun verify(raw:String,jwks:String,client:String,nonce:String,now:Long):Pair<String,String>{
        val jwt=SignedJWT.parse(raw)
        require(jwt.header.algorithm==JWSAlgorithm.RS256){"Unsupported ChatGPT identity signature"}
        val kid=jwt.header.keyID?:error("Missing identity key")
        val publicKey=JWKSet.parse(jwks).getKeyByKeyId(kid) as? RSAKey?:error("Unknown identity key")
        require(jwt.verify(RSASSAVerifier(publicKey))){"Invalid identity signature"}
        val c=jwt.jwtClaimsSet;val aud=c.audience
        require(c.issuer==AUTH&&aud.contains(client)&&(aud.size==1||c.getStringClaim("azp")==client)){"Incorrect ChatGPT identity audience"}
        require(c.expirationTime!=null&&c.expirationTime.time>now-60_000){"Expired identity"}
        require(c.issueTime!=null&&c.issueTime.time<=now+60_000){"Invalid identity issue time"}
        require(c.notBeforeTime==null||c.notBeforeTime.time<=now+60_000){"Identity not yet valid"}
        require(same(c.getStringClaim("nonce")?:"",nonce)){"Incorrect identity nonce"}
        val sub=c.subject?:error("Missing identity")
        val email=c.getStringClaim("email")?:error("Missing verified email")
        require(sub.isNotBlank()&&email.isNotBlank()&&c.getBooleanClaim("email_verified")==true){"Unverified email"}
        return sub to email
    }
}

class ChatGptPlan(context:Context):PlanConnection {
    private val vault=PlanVault(context)
    private val http=PlanHttp()
    private val lock=Any()
    private var record:JSONObject?=null
    private fun state()=record?:vault.read().also{record=it}
    private fun profiles()=state().getJSONObject("profiles")
    private fun profile(id:String)=profiles().optJSONObject(id)
    private fun info(id:String,p:JSONObject)=ChatGptAccount(id,p.getString("email"),p.optString("access").isNotBlank()&&granted(p.optString("scope")))
    private fun activeId()=state().optString("active")
    private fun persist(){vault.save(state())}
    override val hasPendingRegistration:Boolean get()=synchronized(lock){state().optString("pending").isNotBlank()}
    override fun accounts():List<ChatGptAccount> = synchronized(lock){profiles().keys().asSequence().map{info(it,profiles().getJSONObject(it))}.toList()}
    override fun selected():ChatGptAccount? = synchronized(lock){val id=activeId();profile(id)?.let{info(id,it)}}
    override fun select(clientId:String)=synchronized(lock){require(profile(clientId)!=null);state().put("active",clientId);persist()}
    override suspend fun signIn(clientId:String?,openBrowser:(String)->Unit):ChatGptAccount=withContext(Dispatchers.IO){
        try {
            val client=synchronized(lock){clientId?:state().optString("pending").takeIf{validClient(it)}}
            val newRegistration=client==null
            val nonce=randomToken();val stateToken=randomToken();val verifier=randomToken()
            val challenge=Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.UTF_8)),Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            val host=synchronized(lock){vault.host}
            LocalCallback().use{listener->
                val args=linkedMapOf("client_id" to (client?:"dynamic_agent_client"),"ext_agent_host_id" to host,"response_type" to "code","redirect_uri" to listener.redirect,"scope" to scopes,"resource" to API,"state" to stateToken,"nonce" to nonce,"code_challenge_method" to "S256","code_challenge" to challenge)
                if(newRegistration)args["agent_name_hint"]="LiftLog"
                withContext(Dispatchers.Main){openBrowser(AUTH+"/api/accounts/authorize?"+form(args))}
                val p=listener.await(stateToken)
                if(p.containsKey("error"))error("ChatGPT permission was not granted.")
                val issued=p["client_id"]?:client?:error("ChatGPT did not return a client registration")
                require(validClient(issued)&&(client==null||client==issued)){"Unexpected client registration"}
                val code=p["code"]?.takeIf{it.isNotBlank()}?:error("Missing authorization code")
                synchronized(lock){if(profile(issued)==null){state().put("pending",issued);persist()}}
                val token=http.json(AUTH+"/api/accounts/oauth/token",body=form(mapOf("grant_type" to "authorization_code","client_id" to issued,"code" to code,"code_verifier" to verifier,"redirect_uri" to listener.redirect,"resource" to API)),contentType="application/x-www-form-urlencoded")
                val idToken=token.getString("id_token")
                val (sub,email)=PlanIdToken.verify(idToken,http.json(AUTH+"/.well-known/jwks.json").toString(),issued,nonce,System.currentTimeMillis())
                synchronized(lock){
                    val previous=profile(issued);require(previous==null||previous.optString("subject")==sub){"ChatGPT returned a different account"}
                    val next=JSONObject().put("subject",sub).put("email",email)
                    updateTokens(next,token,null)
                    profiles().put(issued,next);state().put("active",issued)
                    if(state().optString("pending")==issued)state().remove("pending")
                    persist();info(issued,next)
                }
            }
        }catch(e:IllegalStateException){throw e}
         catch(_:Exception){throw IllegalStateException("ChatGPT sign-in could not be verified or completed. Reconnect or use browser mode.")}
    }
    private fun updateTokens(p:JSONObject,token:JSONObject,previousScope:String?){
        val scope=token.optString("scope",previousScope?:"")
        require(granted(scope)){"ChatGPT plan permission was not granted"}
        require(token.optString("token_type").equals("Bearer",true)){"Invalid access token type"}
        val access=token.getString("access_token");val refresh=token.optString("refresh_token",p.optString("refresh"));val expiry=token.getLong("expires_in")
        require(access.isNotBlank()&&access!="null"&&refresh.isNotBlank()&&refresh!="null"&&expiry in 1..2592000){"Invalid ChatGPT token response"}
        p.put("access",access).put("refresh",refresh).put("scope",scope).put("expiry",System.currentTimeMillis()+expiry*1000)
    }
    private fun tokenFor(id:String):String=synchronized(lock){
        require(activeId()==id){"Selected ChatGPT account changed"}
        val p=profile(id)?:error("Connect your ChatGPT account")
        check(granted(p.optString("scope"))&&p.optString("access").isNotBlank()){"Connect your ChatGPT plan"}
        if(p.optLong("expiry")<=System.currentTimeMillis()+60_000){
            // Refresh within the lock; a rotated refresh token cannot race another request.
            val response=http.json(AUTH+"/api/accounts/oauth/token",body=form(mapOf("grant_type" to "refresh_token","client_id" to id,"refresh_token" to p.getString("refresh"),"resource" to API)),contentType="application/x-www-form-urlencoded")
            updateTokens(p,response,p.optString("scope"));persist()
        }
        p.getString("access")
    }
    override fun signOut():Boolean=synchronized(lock){
        val id=activeId();val p=profile(id)?:return@synchronized true
        val refresh=p.optString("refresh")
        var confirmed=refresh.isBlank()
        if(refresh.isNotBlank())try{
            val uri=http.json(AUTH+"/.well-known/openid-configuration").getString("revocation_endpoint")
            require(URI(uri).host=="auth.openai.com")
            http.revoke(uri,form(mapOf("token" to refresh,"token_type_hint" to "refresh_token","client_id" to id)));confirmed=true
        }catch(_:Exception){}
        p.remove("access");p.remove("refresh");p.remove("expiry");p.remove("scope");persist()
        confirmed
    }
    override fun models():List<PlanModel> {
        val id=synchronized(lock){activeId()};val data=http.json(API+"/models",tokenFor(id)).getJSONArray("models")
        return (0 until data.length()).mapNotNull{n->val x=data.getJSONObject(n)
            if(x.optString("visibility")=="list"&&x.optString("slug").isNotBlank())PlanModel(x.getString("slug"),x.optString("display_name",x.getString("slug"))) else null}
    }
    override fun reportProvider(model:String):AiProvider {
        val id=synchronized(lock){activeId()}
        return object:AiProvider{
            override fun name()="ChatGPT plan • "+model
            override fun generateReport(summary:WorkoutSummary):AnalysisReport{
                check(summary.sets()>0){"Record a completed set before generating an AI report"}
                val prompt=ReportPrompt.compose(summary)
                require(prompt.length<=100_000){"Select a shorter progress period"}
                val body=JSONObject().put("model",model).put("input",JSONArray().put(JSONObject().put("role","user").put("content",prompt))).put("store",false).put("stream",true)
                val result=http.stream(API+"/responses",tokenFor(id),body.toString())
                return AnalysisReport(name(),System.currentTimeMillis(),result)
            }
        }
    }
}
