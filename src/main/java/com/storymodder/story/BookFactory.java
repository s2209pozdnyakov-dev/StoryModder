package com.storymodder.story;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

import java.util.ArrayList;
import java.util.List;

/** Creates a written book with one chapter of the story. */
public final class BookFactory {
    private static final int PAGE_CHARS = 220;

    private BookFactory() {
    }

    public static ItemStack create(int number, String title, String author, String text) {
        String bookTitle = "Глава " + number + ": " + title;
        if (bookTitle.length() > 32) {
            bookTitle = bookTitle.substring(0, 32);
        }

        List<Filterable<Component>> pages = new ArrayList<>();
        for (String page : paginate(title + "\n\n" + text)) {
            pages.add(Filterable.passThrough(Component.literal(page)));
        }

        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT,
                new WrittenBookContent(Filterable.passThrough(bookTitle), author, 0, pages, true));
        return book;
    }

    /** Splits text into pages at word boundaries. */
    static List<String> paginate(String text) {
        List<String> pages = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split("(?<=\\s)")) {
            if (current.length() + word.length() > PAGE_CHARS && current.length() > 0) {
                pages.add(current.toString().stripTrailing());
                current.setLength(0);
            }
            current.append(word);
        }
        if (current.length() > 0) {
            pages.add(current.toString().stripTrailing());
        }
        return pages;
    }
}
