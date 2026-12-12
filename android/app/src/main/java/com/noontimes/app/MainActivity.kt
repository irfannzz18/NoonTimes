package com.noontimes.app

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZoneId
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val cookies = CookieManager().apply { setCookiePolicy(CookiePolicy.ACCEPT_ALL) }
    private val baseUrl get() = BuildConfig.WEB_APP_URL.trimEnd('/')
    private lateinit var root: LinearLayout
    private val counts = mutableListOf<EditText>()
    private var currentUser = JSONObject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(16,37,31)
        window.navigationBarColor = Color.rgb(16,37,31)
        showLoading()
        request("GET", "/api/me", null, { data ->
            currentUser = data.optJSONObject("user") ?: JSONObject()
            if (currentUser.optString("role") == "school") showSender() else showLogin()
        }, { showLogin() })
    }

    private fun request(method: String, path: String, body: JSONObject?, success: (JSONObject)->Unit, failure: (String)->Unit) {
        executor.execute {
            try {
                val url = URL(baseUrl + path)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 15000
                    readTimeout = 20000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Content-Type", "application/json")
                    cookies.get(url.toURI(), emptyMap()).forEach { (k,v) -> setRequestProperty(k, v.joinToString(";")) }
                    if (body != null) { doOutput = true; outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) } }
                }
                cookies.put(url.toURI(), conn.headerFields)
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }?.trim().orEmpty()
                conn.disconnect()

                // Do not assume every server/proxy error body is a JSON object.
                // Some hosting layers return a JSON string, plain text, or HTML.
                val json = try {
                    when (val parsed = org.json.JSONTokener(text.ifBlank { "{}" }).nextValue()) {
                        is JSONObject -> parsed
                        is org.json.JSONArray -> JSONObject().put("data", parsed)
                        is String -> JSONObject().put(if (code in 200..299) "message" else "error", parsed)
                        else -> JSONObject().put("message", text)
                    }
                } catch (_: Exception) {
                    JSONObject().put(
                        if (code in 200..299) "message" else "error",
                        if (text.isBlank()) "The server returned an empty response."
                        else if (text.startsWith("<")) "The server returned a web page instead of API JSON (HTTP $code). Check the Render service deployment and API URL."
                        else text.take(300)
                    )
                }

                if (code in 200..299) runOnUiThread { success(json) }
                else runOnUiThread {
                    failure(json.optString("error").ifBlank {
                        json.optString("message").ifBlank { "Request failed (HTTP $code)." }
                    })
                }
            } catch (e: Exception) { runOnUiThread { failure(e.message ?: "Unable to connect to NoonBytes server.") } }
        }
    }

    private fun showLoading() { baseScreen(); root.addView(label("Connecting securely to NoonBytes…", 16f, MUTED)) }

    private fun baseScreen() {
        root = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(BG); setPadding(dp(22),dp(20),dp(22),dp(24)) }
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun header(subtitle: String) {
        root.addView(TextView(this).apply { text="N   NoonBytes"; textSize=26f; setTextColor(DARK); typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD) })
        root.addView(label(subtitle,13f,MUTED)); space(22)
    }

    private fun showLogin(error: String? = null) {
        baseScreen(); header("School sender app")
        root.addView(label("Send today's class strength directly to your supplier.",17f,DARK)); space(18)
        val email=edit("School email",InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val password=edit("Password",InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        if(error!=null) root.addView(label(error,13f,Color.rgb(180,55,48)))
        val login=button("Sign in to send reports")
        login.setOnClickListener {
            login.isEnabled=false
            request("POST","/api/auth/login",JSONObject().put("email",email.text.toString().trim()).put("password",password.text.toString()),{ data ->
                currentUser=data.optJSONObject("user") ?: JSONObject()
                if(currentUser.optString("role")=="school") showSender() else showLogin("This APK is only for school senders. Supplier reports are received on the web service.")
            },{ msg -> login.isEnabled=true; showLogin(msg) })
        }
        root.addView(login); space(12)
        root.addView(button("Create a school sender account",true).apply { setOnClickListener { showRegister() } })
        root.addView(label("The supplier receives and reviews reports on the NoonBytes web service. Supplier login is not inside this APK.",12f,MUTED))
    }

    private fun showRegister(error: String? = null) {
        baseScreen(); header("Create school sender account")
        val name=edit("Your full name"); val school=edit("School name")
        val email=edit("School email",InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val password=edit("Password (minimum 10 characters)",InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        if(error!=null) root.addView(label(error,13f,Color.RED))
        root.addView(button("Create account and continue").apply {
            setOnClickListener {
                isEnabled=false
                val body=JSONObject().put("name",name.text.toString().trim()).put("schoolName",school.text.toString().trim()).put("email",email.text.toString().trim()).put("password",password.text.toString())
                request("POST","/api/auth/register-school",body,{ data -> currentUser=data.optJSONObject("user") ?: JSONObject(); showSender() },{ msg -> isEnabled=true; showRegister(msg) })
            }
        })
        root.addView(button("Back to sign in",true).apply { setOnClickListener { showLogin() } })
    }

    private fun showSender(message: String? = null) {
        baseScreen(); header("School sender · ${currentUser.optString("school_name","School")}")
        val today=LocalDate.now(ZoneId.of("Asia/Kolkata")).format(DateTimeFormatter.ofPattern("EEEE, dd MMM yyyy"))
        root.addView(label(today+" · India time",13f,MUTED)); space(14)
        root.addView(label("Today's class strength",20f,DARK))
        root.addView(label("Enter counts only. No student names are collected.",13f,MUTED))
        counts.clear()
        for(i in 1..10) {
            val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; setPadding(0,dp(5),0,dp(5)) }
            val classLabel=label("Class $i",15f,DARK).apply { layoutParams=LinearLayout.LayoutParams(dp(105),-2) }; row.addView(classLabel)
            val input=EditText(this).apply { hint="0"; inputType=InputType.TYPE_CLASS_NUMBER; textSize=16f; setSingleLine(true); setPadding(dp(12),dp(8),dp(12),dp(8)); setBackgroundColor(Color.WHITE) }
            input.layoutParams=LinearLayout.LayoutParams(0,dp(48),1f)
            input.addTextChangedListener(object: android.text.TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { updateTotal() }
                override fun afterTextChanged(s:android.text.Editable?) {}
            })
            counts.add(input); row.addView(input); root.addView(row)
        }
        space(10)
        root.addView(label("TOTAL LUNCH BOXES: 0",19f,GREEN).apply { tag="total" })
        val day=Spinner(this).apply { adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("Full school day","Half day")) }
        root.addView(label("School day",13f,MUTED)); root.addView(day)
        val note=edit("Optional note")
        if(message!=null) root.addView(label(message,14f,GREEN))
        root.addView(button("SEND REPORT TO SUPPLIER").apply {
            setOnClickListener {
                val strengths=JSONObject(); var valid=true
                counts.forEachIndexed { i,field -> val value=field.text.toString().toIntOrNull(); if(value==null||value<0||value>5000) valid=false else strengths.put((i+1).toString(),value) }
                if(!valid) { root.addView(label("Enter a whole-number count from 0 to 5000 in every class.",13f,Color.RED)); return@setOnClickListener }
                isEnabled=false
                val body=JSONObject().put("strengths",strengths).put("schoolDay",if(day.selectedItemPosition==0)"full" else "half").put("note",note.text.toString())
                request("POST","/api/reports",body,{ data -> showSender(data.optString("message","Report sent successfully.")) },{ msg -> isEnabled=true; showSender(msg) })
            }
        })
        space(8)
        root.addView(label("This APK sends reports to the NoonBytes web service. Supplier users receive and review them there.",12f,MUTED))
        space(14)
        root.addView(button("Sign out",true).apply { setOnClickListener { request("POST","/api/auth/logout",JSONObject(),{ cookies.cookieStore.removeAll(); currentUser=JSONObject(); showLogin() },{ cookies.cookieStore.removeAll(); currentUser=JSONObject(); showLogin() }) } })
    }

    private fun updateTotal() {
        val sum=counts.sumOf { it.text.toString().toIntOrNull() ?: 0 }
        root.findViewWithTag<TextView>("total")?.text="TOTAL LUNCH BOXES: $sum"
    }
    private fun edit(hintText:String,type:Int=InputType.TYPE_CLASS_TEXT):EditText {
        val e=EditText(this).apply { hint=hintText; inputType=type; textSize=15f; setSingleLine(true); setPadding(dp(14),dp(10),dp(14),dp(10)); setBackgroundColor(Color.WHITE) }
        e.layoutParams=LinearLayout.LayoutParams(-1,dp(52)).apply { bottomMargin=dp(10) }; root.addView(e); return e
    }
    private fun button(text:String,secondary:Boolean=false)=Button(this).apply {
        this.text=text; isAllCaps=false; textSize=15f; setTextColor(if(secondary)DARK else Color.WHITE)
        setBackgroundTintList(android.content.res.ColorStateList.valueOf(if(secondary)Color.rgb(225,234,228) else GREEN))
        layoutParams=LinearLayout.LayoutParams(-1,dp(52)).apply { bottomMargin=dp(10) }
    }
    private fun label(text:String,size:Float,color:Int)=TextView(this).apply { this.text=text; textSize=size; setTextColor(color); setPadding(0,dp(4),0,dp(4)) }
    private fun space(value:Int) { root.addView(View(this),LinearLayout.LayoutParams(1,dp(value))) }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    override fun onDestroy() { executor.shutdown(); super.onDestroy() }
    companion object {
        private val BG=Color.rgb(246,248,244)
        private val DARK=Color.rgb(16,37,31)
        private val MUTED=Color.rgb(103,120,111)
        private val GREEN=Color.rgb(30,107,79)
    }
}
