package com.debanshu777.caraml.features.chat.presentation.components

import com.debanshu777.caraml.features.chat.domain.GenerationMode

internal enum class IdeaSubject { Notes, Letter, Noodles, Hills, Night, Cloud }

internal data class StarterIdea(val subject: IdeaSubject, val title: String, val prompt: String)

internal const val IdeaPageCount = 2

/** Each scene has a version for writing, illustration and motion. No network or inference required. */
internal fun starterIdeas(mode: GenerationMode, page: Int): List<StarterIdea> = when (mode) {
    GenerationMode.Text -> if (page == 0) listOf(
        StarterIdea(IdeaSubject.Notes, "Summarize my notes", "Summarize the key points and next steps from these notes:\n"),
        StarterIdea(IdeaSubject.Letter, "Rewrite a draft", "Rewrite this in a clear, friendly voice:\n"),
        StarterIdea(IdeaSubject.Noodles, "Space noodles", "Write a story about a tiny astronaut who opens a noodle shop."),
    ) else listOf(
        StarterIdea(IdeaSubject.Hills, "Plan a day outdoors", "Help me plan a day outdoors. Ask about my location, time and budget first."),
        StarterIdea(IdeaSubject.Cloud, "Explain a tricky idea", "Explain this in simple terms using an everyday example:\n"),
        StarterIdea(IdeaSubject.Night, "Midnight mystery", "Write the opening of a mystery set on the last train of the night."),
    )
    GenerationMode.Image -> if (page == 0) listOf(
        StarterIdea(IdeaSubject.Hills, "Paper landscape", "A mountain range cut from layers of handmade paper, long shadows in apricot light."),
        StarterIdea(IdeaSubject.Night, "Neon rain", "A rainy street at midnight seen through a taxi window, neon reflections on wet asphalt."),
        StarterIdea(IdeaSubject.Noodles, "Space noodles", "A tiny noodle shop on the moon, clay miniature, warm lantern light."),
    ) else listOf(
        StarterIdea(IdeaSubject.Letter, "A letter from the sea", "An open envelope with tiny waves spilling out, screen print on cream paper."),
        StarterIdea(IdeaSubject.Cloud, "Cloud islands", "A village floating on a cloud, tiny red roofs, morning light, watercolor."),
        StarterIdea(IdeaSubject.Notes, "Botanical sketchbook", "An ink sketch of ferns on a notebook page with pressed wildflowers, overhead view."),
    )
    GenerationMode.Video -> if (page == 0) listOf(
        StarterIdea(IdeaSubject.Cloud, "Cloud study", "A time lapse of fluffy clouds crossing a mountain ridge, camera locked."),
        StarterIdea(IdeaSubject.Night, "Night train", "A train slides past a rainy platform, warm window light moving across the ground."),
        StarterIdea(IdeaSubject.Noodles, "Space noodles", "An astronaut flips noodles in a tiny kitchen in slow motion, steam drifting upward."),
    ) else listOf(
        StarterIdea(IdeaSubject.Letter, "Paper flight", "An envelope folds into a paper plane and glides past a sunlit window."),
        StarterIdea(IdeaSubject.Hills, "First light", "The sun rises over layered paper mountains as the camera moves slowly forward."),
        StarterIdea(IdeaSubject.Notes, "Living sketchbook", "A pencil drawing of a fern uncurls from a sketchbook, overhead camera."),
    )
}
