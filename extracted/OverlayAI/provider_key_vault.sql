-- Run this once in Supabase Dashboard -> SQL Editor.
create table if not exists public.provider_key_vault (
    user_id uuid primary key references auth.users(id) on delete cascade,
    iv text not null,
    ciphertext text not null,
    updated_at timestamptz not null default now()
);

alter table public.provider_key_vault enable row level security;

drop policy if exists "Users can read their own provider key backup" on public.provider_key_vault;
create policy "Users can read their own provider key backup"
    on public.provider_key_vault for select
    to authenticated
    using (auth.uid() = user_id);

drop policy if exists "Users can insert their own provider key backup" on public.provider_key_vault;
create policy "Users can insert their own provider key backup"
    on public.provider_key_vault for insert
    to authenticated
    with check (auth.uid() = user_id);

drop policy if exists "Users can update their own provider key backup" on public.provider_key_vault;
create policy "Users can update their own provider key backup"
    on public.provider_key_vault for update
    to authenticated
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

drop policy if exists "Users can delete their own provider key backup" on public.provider_key_vault;
create policy "Users can delete their own provider key backup"
    on public.provider_key_vault for delete
    to authenticated
    using (auth.uid() = user_id);

grant select, insert, update, delete on public.provider_key_vault to authenticated;

notify pgrst, 'reload schema';
