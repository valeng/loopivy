# Parts of smbj and its MBassador that Android lacks and Loopivy never reaches: signing in with Kerberos, and filters that
# are written as text. smbj itself leaves Kerberos out on Android.
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**
