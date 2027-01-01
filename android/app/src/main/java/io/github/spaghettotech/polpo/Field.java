package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;

/** A text field that stays in its place on a low screen: the keyboard does not cover everything with a page of its own. */
@SuppressLint("AppCompatCustomView")
class Field extends EditText {

    static final int IN_PLACE = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN;

    Field(Context c) {
        super(c);
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo out) {
        InputConnection ic = super.onCreateInputConnection(out);
        out.imeOptions |= IN_PLACE;
        return ic;
    }
}
