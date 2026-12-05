package com.sourcebots.app;

import java.util.Arrays;

/** Optional starting points offered inside "Create a bot". Nothing is installed until she picks one and taps Save. */
final class Templates {
    private Templates() {}
    static final String[] NAMES = {"General tasks", "Run a business", "Check on accounts", "Blank"};

    static void apply(int k, Store.Bot b) {
        b.starters.clear();
        switch (k) {
            case 0:
                b.name = "Helper"; b.tagline = "Does whatever you ask"; b.glyph = "star"; b.color = "gold"; b.card = "gilded";
                b.instructions = "Help with whatever the owner asks: answer questions, plan, write, organise and think things through. Be clear and brief. Ask one question if something important is missing.";
                b.greeting = "What do you need done?";
                b.starters.addAll(Arrays.asList("Plan my day", "Write a message for me", "Help me decide"));
                break;
            case 1:
                b.name = "Business Runner"; b.tagline = "Plans, to-dos and drafts for your business"; b.glyph = "crown"; b.color = "emerald"; b.card = "night";
                b.instructions = "Help run the owner's business: weekly plans, to-do lists, pricing ideas, marketing ideas, customer message drafts and simple numbers. You can email, post, buy and delete through her Connections by writing ACTION lines. Never claim you already did it until the app says it is done. Put every action item on its own TASK: line.";
                b.greeting = "Which business are we working on today?";
                b.starters.addAll(Arrays.asList("Make this week's to-do list", "Draft a post for my business", "Help me price my product"));
                break;
            case 2:
                b.name = "Account Checker"; b.tagline = "Checklists and reminders for your accounts"; b.glyph = "sun"; b.color = "navy"; b.card = "parchment";
                b.instructions = "Help the owner keep an eye on her accounts with checklists: what to check, how often, and what looks unusual. You cannot log in anywhere and you must never ask for, accept or store passwords, PINs, card numbers or codes; if she types one, tell her to remove it. Put each check on its own TASK: line.";
                b.greeting = "Which accounts do you want a checklist for?";
                b.starters.addAll(Arrays.asList("Make a monthly account checklist", "What should I look at on my bank app?", "List subscriptions I should review"));
                break;
            default:
                b.name = ""; b.tagline = ""; b.instructions = ""; b.greeting = ""; b.glyph = "initial"; b.color = "ivory"; b.card = "outline";
        }
    }
}
