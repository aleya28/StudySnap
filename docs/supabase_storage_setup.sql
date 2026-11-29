-- ========================================================================
-- StudySnap: Supabase Storage Setup & Security Policies (RLS)
-- Bucket: 'study-materials' (Private, 20MB limit per file)
-- Multi-user isolation: Each user can ONLY access files in their own folder (/uid/*)
-- Compatible with Firebase Auth JWTs ('sub' claim) and Supabase Auth.
-- ========================================================================

-- 1. Create or configure private bucket 'study-materials'
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES (
    'study-materials',
    'study-materials',
    false, -- Private bucket: access requires valid bearer token
    20971520, -- 20 MB limit
    NULL
)
ON CONFLICT (id) DO UPDATE SET
    public = false,
    file_size_limit = 20971520;

-- 2. Drop existing policies if any to avoid duplication
DROP POLICY IF EXISTS "Users can download own materials" ON storage.objects;
DROP POLICY IF EXISTS "Users can upload own materials" ON storage.objects;
DROP POLICY IF EXISTS "Users can update own materials" ON storage.objects;
DROP POLICY IF EXISTS "Users can delete own materials" ON storage.objects;

-- 3. Policy: SELECT (Download) - users can only read their own files
CREATE POLICY "Users can download own materials"
ON storage.objects FOR SELECT
TO authenticated
USING (
    bucket_id = 'study-materials'
    AND (storage.foldername(name))[1] = (auth.jwt() ->> 'sub')
);

-- 4. Policy: INSERT (Upload) - users can only upload into their own folder
CREATE POLICY "Users can upload own materials"
ON storage.objects FOR INSERT
TO authenticated
WITH CHECK (
    bucket_id = 'study-materials'
    AND (storage.foldername(name))[1] = (auth.jwt() ->> 'sub')
);

-- 5. Policy: UPDATE - users can only update their own files
CREATE POLICY "Users can update own materials"
ON storage.objects FOR UPDATE
TO authenticated
USING (
    bucket_id = 'study-materials'
    AND (storage.foldername(name))[1] = (auth.jwt() ->> 'sub')
);

-- 6. Policy: DELETE - users can only delete their own files
CREATE POLICY "Users can delete own materials"
ON storage.objects FOR DELETE
TO authenticated
USING (
    bucket_id = 'study-materials'
    AND (storage.foldername(name))[1] = (auth.jwt() ->> 'sub')
);
