# MelaReady v0.2 — Android Studio aur Shared Team

## Android app

1. ZIP extract karein.
2. Android Studio mein extracted `MelaReady` folder open karein.
3. Gradle JDK **17** select karein. Java 25 select na karein.
4. Gradle sync ke baad app run karein.

App ke local event, practice, map aur Help Now features server ke bina kaam karte hain.

## Do devices par shared team

Android Studio ke Terminal mein project root se:

```text
python server/server.py --host 0.0.0.0 --port 8080
```

- Emulator URL: `http://10.0.2.2:8080`
- Physical phone: laptop aur phone same trusted Wi-Fi par hon. Windows `ipconfig` se laptop ka IPv4 dekhein, jaise `http://192.168.1.8:8080`.
- Windows Firewall prompt aaye to sirf private network allow karein.
- App → Team → Shared team workspace → URL → Connect.
- Dono devices par alag account banayein. Device 1 event banakar invite code de; device 2 join kare.

Demo server local SQLite file banata hai. Yeh controlled hackathon test ke liye hai, public production/emergency deployment ke liye nahi. Public hosting se pehle HTTPS, backups, moderation, recovery, deletion/retention and operational monitoring add karne honge.

## Test server

```text
cd server
python -m unittest -v test_server.py
```

## Voice

Team voice screen safety-labelled preview hai. Is v0.2 ZIP mein audio transport service connected nahi hai. App shared tasks/reports ko working voice samajhkar claim na karein.
