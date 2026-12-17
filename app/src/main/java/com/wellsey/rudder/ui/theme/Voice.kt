package com.wellsey.rudder.ui.theme

/**
 * What the silly themes say. Each function returns null for the normal voice, so callers keep
 * their own wording: `Say.offline(name) ?: "Can't reach $name"`. Real facts (names, numbers,
 * titles) always stay in the line; the theme only changes the tone around them.
 */
object Say {
    private enum class K {
        Greeting, Nothing, Speed, Offline, NoResults, Delete, Requests, Watching, Ready, Stuck, Disk, Hot, Title, Settings, Sign
    }

    /** The voice in use right now, or null for the normal one. */
    private fun lines(): Map<K, List<String>>? {
        val v = Looks.skin.value.voice
        return when (v) {
            Voice.Plain -> null
            Voice.Pirate -> Pirate
            Voice.Trailer -> Trailer
            Voice.Mum -> Mum
            Voice.Rude -> when (Looks.rude.value) {
                Rudeness.Cheeky -> Cheeky
                Rudeness.Rude -> Rude
                Rudeness.Savage -> Savage
                Rudeness.Cockney -> Cockney
            }
        }
    }

    val talking: Boolean get() = Looks.skin.value.voice != Voice.Plain

    // Pick a line that stays put for ten minutes, so text doesn't flicker every time a page redraws.
    private fun say(k: K, vararg args: Pair<String, Any>, salt: String = ""): String? {
        val list = lines()?.get(k)?.takeIf { it.isNotEmpty() } ?: return null
        val slot = System.currentTimeMillis() / 600_000
        val i = Math.floorMod((k.name + salt).hashCode() * 31 + slot.toInt(), list.size)
        var s = list[i]
        args.forEach { (key, value) -> s = s.replace("{$key}", value.toString()) }
        return s
    }

    fun greeting() = say(K.Greeting)
    fun nothingDownloading() = say(K.Nothing)
    fun speed(speed: String) = say(K.Speed, "s" to speed)
    fun offline(name: String) = say(K.Offline, "name" to name, salt = name)
    fun noResults() = say(K.NoResults)
    fun delete() = say(K.Delete)
    fun requests(n: Int) = say(K.Requests, "n" to n)
    fun watching(who: String, what: String) = say(K.Watching, "who" to who, "what" to what, salt = who + what)
    fun ready(what: String) = say(K.Ready, "what" to what, salt = what)
    fun stuck(n: Int) = say(K.Stuck, "n" to n)
    fun disk(pct: Int) = say(K.Disk, "n" to pct)
    fun hot(temp: Int) = say(K.Hot, "n" to temp)
    fun sign() = say(K.Sign)

    /** A little line under a page's title. */
    fun title(page: String): String? =
        if (page.equals("Settings", true)) say(K.Settings) else say(K.Title, salt = page)

    private val Pirate = mapOf(
        K.Greeting to listOf("Ahoy, Cap'n! The ship be ready.", "Arr, welcome aboard, ye scallywag.", "Yo ho! What be we plunderin' today?"),
        K.Nothing to listOf("The hold be empty, Cap'n.", "No booty sailin' in. Calm seas.", "Nary a sail on the horizon."),
        K.Speed to listOf("Booty sailin' in at {s}. Arr!", "Haulin' treasure aboard at {s}."),
        K.Offline to listOf("{name} be lost at sea!", "No word from {name}. Feared sunk, Cap'n."),
        K.NoResults to listOf("No treasure here, matey.", "X marks… nothin'. Arr."),
        K.Delete to listOf("Make it walk the plank?", "Feed it to the fishes?"),
        K.Requests to listOf("{n} landlubbers be beggin' for booty", "{n} petitions from the crew, Cap'n"),
        K.Watching to listOf("{who} be watchin' {what}, arr", "{who} has {what} on the spyglass"),
        K.Ready to listOf("{what} be in port! Hoist the popcorn.", "{what} has docked, Cap'n!"),
        K.Stuck to listOf("{n} ships run aground", "{n} downloads be stuck in the doldrums"),
        K.Disk to listOf("The hold be {n}% full, Cap'n! No room for more booty."),
        K.Hot to listOf("The engine room be {n}°C! Fetch a bucket!"),
        K.Title to listOf("Arr.", "Shiver me timbers.", "Steady as she goes.", "All hands on deck!"),
        K.Settings to listOf("Trim the sails, Cap'n."),
        K.Sign to listOf("Arr!"),
    )

    private val Trailer = mapOf(
        K.Greeting to listOf("In a world… where one person… has too many shows.", "This winter… one viewer… will press play.", "They said it couldn't be streamed. They were wrong."),
        K.Nothing to listOf("In a world… where nothing… is downloading.", "Silence. Stillness. No downloads. Coming soon."),
        K.Speed to listOf("One download. {s}. No turning back.", "{s}. The race… is on."),
        K.Offline to listOf("{name} has gone dark. And it's not coming back… without a restart."),
        K.NoResults to listOf("Some films… were never meant to be found."),
        K.Delete to listOf("Some files must be sacrificed… so others may live."),
        K.Requests to listOf("{n} requests. One hero. Zero patience."),
        K.Watching to listOf("{who}. {what}. This time… it's personal."),
        K.Ready to listOf("{what}. Now showing. In your living room."),
        K.Stuck to listOf("{n} downloads. Trapped. Running out of time."),
        K.Disk to listOf("{n}% full. Every disk… has its breaking point."),
        K.Hot to listOf("{n}°C. The heat… is on."),
        K.Title to listOf("Coming soon.", "Rated R for Rudder.", "From the people who brought you Sonarr.", "Based on a true story."),
        K.Settings to listOf("Directed by you."),
        K.Sign to listOf("Coming\nsoon"),
    )

    private val Mum = mapOf(
        K.Greeting to listOf("Hello love! Have you eaten?", "There you are! You never ring.", "Hiya sweetheart. Wrap up warm."),
        K.Nothing to listOf("Nothing downloading, love. Go outside for a bit.", "All quiet. Why not tidy your room?"),
        K.Speed to listOf("Your programmes are coming down at {s}, love.", "{s}. Put the kettle on while you wait."),
        K.Offline to listOf("{name} isn't answering, love. Try turning it off and on. Your dad always does that."),
        K.NoResults to listOf("Couldn't find it, love. Did you look properly?"),
        K.Delete to listOf("Are you sure, love? You might want it later."),
        K.Requests to listOf("{n} people want things off you. Popular, aren't you!"),
        K.Watching to listOf("{who} is watching {what}. Not too late, mind."),
        K.Ready to listOf("{what} is ready, love. Don't stay up all night."),
        K.Stuck to listOf("{n} downloads are stuck, love. Shall I get your dad?"),
        K.Disk to listOf("{n}% full! You're just like your uncle. Never throw anything away."),
        K.Hot to listOf("{n}°C! Open a window, love."),
        K.Title to listOf("Proud of you, love.", "Don't forget your coat.", "Have you drunk enough water today?", "Ring your nan."),
        K.Settings to listOf("Don't go changing everything now."),
        K.Sign to listOf("Love\nyou x"),
    )

    private val Cheeky = mapOf(
        K.Greeting to listOf("Oh. You're back.", "Look who it is.", "Back again? Don't you have a job?"),
        K.Nothing to listOf("Nothing downloading. Did you actually watch something? Proud of you. Briefly."),
        K.Speed to listOf("{s}. Go make a cuppa. Make it a career."),
        K.Offline to listOf("Can't reach {name}. Did you try turning it off and on again? No. You didn't."),
        K.NoResults to listOf("No results. Have you tried spelling it right?"),
        K.Delete to listOf("Delete it? Finally, a good decision."),
        K.Requests to listOf("{n} more requests. You'll never watch them."),
        K.Watching to listOf("{who} is watching {what}. I'm not judging. I am."),
        K.Ready to listOf("{what} is ready. Off you pop, couch potato."),
        K.Stuck to listOf("{n} downloads stuck. Shocking. Well, not really."),
        K.Disk to listOf("{n}% full. You're not watching all that and we both know it."),
        K.Hot to listOf("{n}°C. A bit like you after the stairs."),
        K.Title to listOf("Ugh.", "Fine. Here.", "You again.", "Try not to break anything."),
        K.Settings to listOf("Fiddle away. It won't help."),
        K.Sign to listOf("Ugh"),
    )

    private val Rude = mapOf(
        K.Greeting to listOf("Oh great, it's you.", "Back for more crap telly?", "Ugh. What do you want now?"),
        K.Nothing to listOf("Nothing downloading. Even your server's given up on you."),
        K.Speed to listOf("{s}. My nan downloads faster, and she's dead."),
        K.Offline to listOf("{name} is down. Bet you broke it, you absolute plank."),
        K.NoResults to listOf("Nothing. Zero. Learn to type, you plonker."),
        K.Delete to listOf("Bin it. Your taste's crap anyway."),
        K.Requests to listOf("{n} requests. Everyone wants stuff off you and you can't even sort your own life out."),
        K.Watching to listOf("{who} is watching {what}. Bloody hell, really?"),
        K.Ready to listOf("{what} is ready. Go on, rot your brain."),
        K.Stuck to listOf("{n} downloads stuck. Like your career."),
        K.Disk to listOf("{n}% full of crap you'll never watch."),
        K.Hot to listOf("{n}°C. Your server's sweating more than you at the gym. Not that you go."),
        K.Title to listOf("What now?", "Oh, this page. Brilliant.", "Don't touch anything, you muppet.", "Bloody hell, you again."),
        K.Settings to listOf("Change whatever you like. It'll still be a mess."),
        K.Sign to listOf("Piss\noff"),
    )

    private val Savage = mapOf(
        K.Greeting to listOf("Oh for fuck's sake, it's you.", "Morning, you lazy twat.", "Back again, you sad cunt? Go outside."),
        K.Nothing to listOf("Nothing downloading. Fuck all happening. Like your life.", "Fuck all in the queue, you idle cunt."),
        K.Speed to listOf("{s}. Fucking glacial. Go and touch grass.", "{s}. Shit speed for a shit person."),
        K.Offline to listOf("{name} is fucked. Well done, you've broken it, you muppet.", "{name} has died. What the fuck did you do?"),
        K.NoResults to listOf("Fuck all found. Learn to spell, you cunt."),
        K.Delete to listOf("Delete that shit. Best decision you've made all year."),
        K.Requests to listOf("{n} requests. Who the fuck are all these people?"),
        K.Watching to listOf("{who} is watching {what}. Fucking hell, have some taste."),
        K.Ready to listOf("{what} is ready. Go on, rot on the sofa, you lazy shit."),
        K.Stuck to listOf("{n} downloads stuck. Shit's broken. Shocker."),
        K.Disk to listOf("{n}% full. You hoarding little shit."),
        K.Hot to listOf("{n}°C. Your server's about to fucking melt."),
        K.Title to listOf("What the fuck do you want?", "Oh, this shit again.", "Fuck me, you're keen.", "Don't fuck it up, you twat."),
        K.Settings to listOf("Fiddle all you like, you twat. Won't fix you."),
        K.Sign to listOf("Fuck\noff"),
    )

    private val Cockney = mapOf(
        K.Greeting to listOf("Oi oi! Look what the cat dragged in, you slag.", "Alright, you mug? Get the kettle on.", "Gordon Bennett, it's you again, you muppet."),
        K.Nothing to listOf("Nuffink downloadin'. Bone idle, like you, you lazy git."),
        K.Speed to listOf("{s}? Slower than me nan up the apples and pears, you plum."),
        K.Offline to listOf("{name}'s gone brown bread, innit. You've only gone and broke it, you mug."),
        K.NoResults to listOf("Nuffink, mate. Use your loaf, you thick cunt."),
        K.Delete to listOf("Bin it, son. It was a load of old pony anyway."),
        K.Requests to listOf("{n} requests? Who d'you think you are, Del Boy? Sort it out, you wally."),
        K.Watching to listOf("{who}'s watchin' {what}. Leave it out, you're 'avin' a bubble, ain't ya?"),
        K.Ready to listOf("{what}'s ready, you muppet. Get your arse on the sofa, you lazy sod."),
        K.Stuck to listOf("{n} downloads stuck, innit. Proper cream crackered, the lot of 'em."),
        K.Disk to listOf("{n}% full! Worse than a Sunday market, you hoardin' git."),
        K.Hot to listOf("{n}°C! Server's sweatin' like a dodgy geezer at customs."),
        K.Title to listOf("Oi oi!", "Wotcha want now, ya muppet?", "'Ave a butcher's, then piss off.", "Don't get your knickers in a twist, you tart."),
        K.Settings to listOf("Fiddlin' again? Leave it out, you plonker."),
        K.Sign to listOf("Oi!\nMug"),
    )
}
