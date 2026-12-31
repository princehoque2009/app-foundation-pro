export type Json =
  | string
  | number
  | boolean
  | null
  | { [key: string]: Json | undefined }
  | Json[]

export type Database = {
  // Allows to automatically instantiate createClient with right options
  // instead of createClient<Database, { PostgrestVersion: 'XX' }>(URL, KEY)
  __InternalSupabase: {
    PostgrestVersion: "13.0.5"
  }
  public: {
    Tables: {
      ad_analytics: {
        Row: {
          ad_id: string
          country: string | null
          created_at: string
          device_type: string | null
          event_type: string
          id: string
          user_id: string | null
        }
        ComputedFields: never
        Insert: {
          ad_id: string
          country?: string | null
          created_at?: string
          device_type?: string | null
          event_type: string
          id?: string
          user_id?: string | null
        }
        Update: {
          ad_id?: string
          country?: string | null
          created_at?: string
          device_type?: string | null
          event_type?: string
          id?: string
          user_id?: string | null
        }
        Relationships: [
          {
            foreignKeyName: "ad_analytics_ad_id_fkey"
            columns: ["ad_id"]
            isOneToOne: false
            referencedRelation: "advertisements"
            referencedColumns: ["id"]
          },
        ]
      }
      admin_logs: {
        Row: {
          action_type: string
          admin_id: string
          created_at: string | null
          details: Json | null
          id: string
          target_id: string | null
          target_type: string | null
        }
        ComputedFields: never
        Insert: {
          action_type: string
          admin_id: string
          created_at?: string | null
          details?: Json | null
          id?: string
          target_id?: string | null
          target_type?: string | null
        }
        Update: {
          action_type?: string
          admin_id?: string
          created_at?: string | null
          details?: Json | null
          id?: string
          target_id?: string | null
          target_type?: string | null
        }
        Relationships: []
      }
      advertisements: {
        Row: {
          ad_type: string
          clicks: number
          created_at: string
          created_by: string
          daily_impression_limit: number | null
          description: string | null
          end_date: string | null
          id: string
          impressions: number
          is_active: boolean
          media_url: string | null
          start_date: string | null
          target_content_types: string[] | null
          target_countries: string[] | null
          target_roles: string[] | null
          target_url: string | null
          title: string
          updated_at: string
        }
        ComputedFields: never
        Insert: {
          ad_type: string
          clicks?: number
          created_at?: string
          created_by: string
          daily_impression_limit?: number | null
          description?: string | null
          end_date?: string | null
          id?: string
          impressions?: number
          is_active?: boolean
          media_url?: string | null
          start_date?: string | null
          target_content_types?: string[] | null
          target_countries?: string[] | null
          target_roles?: string[] | null
          target_url?: string | null
          title: string
          updated_at?: string
        }
        Update: {
          ad_type?: string
          clicks?: number
          created_at?: string
          created_by?: string
          daily_impression_limit?: number | null
          description?: string | null
          end_date?: string | null
          id?: string
          impressions?: number
          is_active?: boolean
          media_url?: string | null
          start_date?: string | null
          target_content_types?: string[] | null
          target_countries?: string[] | null
          target_roles?: string[] | null
          target_url?: string | null
          title?: string
          updated_at?: string
        }
        Relationships: [
          {
            foreignKeyName: "advertisements_created_by_fkey"
            columns: ["created_by"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      advisor_suggestions: {
        Row: {
          advisor_id: string
          context: string | null
          created_at: string | null
          id: string
          message: string
          opened_at: string | null
          priority: string
          seen_at: string | null
          status: string
          target_id: string | null
          target_type: string | null
          user_id: string
        }
        ComputedFields: never
        Insert: {
          advisor_id: string
          context?: string | null
          created_at?: string | null
          id?: string
          message: string
          opened_at?: string | null
          priority?: string
          seen_at?: string | null
          status?: string
          target_id?: string | null
          target_type?: string | null
          user_id: string
        }
        Update: {
          advisor_id?: string
          context?: string | null
          created_at?: string | null
          id?: string
          message?: string
          opened_at?: string | null
          priority?: string
          seen_at?: string | null
          status?: string
          target_id?: string | null
          target_type?: string | null
          user_id?: string
        }
        Relationships: []
      }
      anniversary_capsules: {
        Row: {
          created_at: string
          id: string
          message: string
          opens_at: string
          updated_at: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          message: string
          opens_at?: string
          updated_at?: string
          user_id: string
        }
        Update: {
          created_at?: string
          id?: string
          message?: string
          opens_at?: string
          updated_at?: string
          user_id?: string
        }
        Relationships: []
      }
      anniversary_collectibles: {
        Row: {
          badge: string
          created_at: string
          earned_at: string
          id: string
          updated_at: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          badge: string
          created_at?: string
          earned_at?: string
          id?: string
          updated_at?: string
          user_id: string
        }
        Update: {
          badge?: string
          created_at?: string
          earned_at?: string
          id?: string
          updated_at?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "anniversary_collectibles_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      app_settings: {
        Row: {
          description: string | null
          id: string
          setting_key: string
          setting_value: NonNullable<Json>
          updated_at: string | null
          updated_by: string | null
        }
        ComputedFields: never
        Insert: {
          description?: string | null
          id?: string
          setting_key: string
          setting_value?: NonNullable<Json>
          updated_at?: string | null
          updated_by?: string | null
        }
        Update: {
          description?: string | null
          id?: string
          setting_key?: string
          setting_value?: NonNullable<Json>
          updated_at?: string | null
          updated_by?: string | null
        }
        Relationships: []
      }
      blocked_users: {
        Row: {
          blocked_user_id: string
          created_at: string | null
          id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          blocked_user_id: string
          created_at?: string | null
          id?: string
          user_id: string
        }
        Update: {
          blocked_user_id?: string
          created_at?: string | null
          id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "blocked_users_blocked_user_id_fkey"
            columns: ["blocked_user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "blocked_users_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      call_invite_ice: {
        Row: {
          call_id: string
          candidate: NonNullable<Json>
          created_at: string
          id: string
          sender_id: string
        }
        ComputedFields: never
        Insert: {
          call_id: string
          candidate: NonNullable<Json>
          created_at?: string
          id?: string
          sender_id: string
        }
        Update: {
          call_id?: string
          candidate?: NonNullable<Json>
          created_at?: string
          id?: string
          sender_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "call_invite_ice_call_id_fkey"
            columns: ["call_id"]
            isOneToOne: false
            referencedRelation: "call_invites"
            referencedColumns: ["id"]
          },
        ]
      }
      call_invites: {
        Row: {
          answer: Json | null
          call_type: string
          caller_id: string
          conversation_id: string
          created_at: string
          duration: number | null
          expires_at: string
          id: string
          offer: Json | null
          receiver_id: string
          status: string
          updated_at: string
        }
        ComputedFields: never
        Insert: {
          answer?: Json | null
          call_type: string
          caller_id: string
          conversation_id: string
          created_at?: string
          duration?: number | null
          expires_at?: string
          id: string
          offer?: Json | null
          receiver_id: string
          status?: string
          updated_at?: string
        }
        Update: {
          answer?: Json | null
          call_type?: string
          caller_id?: string
          conversation_id?: string
          created_at?: string
          duration?: number | null
          expires_at?: string
          id?: string
          offer?: Json | null
          receiver_id?: string
          status?: string
          updated_at?: string
        }
        Relationships: [
          {
            foreignKeyName: "call_invites_conversation_id_fkey"
            columns: ["conversation_id"]
            isOneToOne: false
            referencedRelation: "conversations"
            referencedColumns: ["id"]
          },
        ]
      }
      chat_group_members: {
        Row: {
          group_id: string
          id: string
          joined_at: string
          role: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          group_id: string
          id?: string
          joined_at?: string
          role?: string
          user_id: string
        }
        Update: {
          group_id?: string
          id?: string
          joined_at?: string
          role?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "chat_group_members_group_id_fkey"
            columns: ["group_id"]
            isOneToOne: false
            referencedRelation: "chat_groups"
            referencedColumns: ["id"]
          },
        ]
      }
      chat_groups: {
        Row: {
          avatar_url: string | null
          created_at: string
          created_by: string
          description: string | null
          id: string
          name: string
          updated_at: string
        }
        ComputedFields: never
        Insert: {
          avatar_url?: string | null
          created_at?: string
          created_by: string
          description?: string | null
          id?: string
          name: string
          updated_at?: string
        }
        Update: {
          avatar_url?: string | null
          created_at?: string
          created_by?: string
          description?: string | null
          id?: string
          name?: string
          updated_at?: string
        }
        Relationships: []
      }
      chat_preferences: {
        Row: {
          conversation_id: string
          created_at: string
          id: string
          nickname: string | null
          quick_reactions: string[] | null
          theme: string | null
          updated_at: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          conversation_id: string
          created_at?: string
          id?: string
          nickname?: string | null
          quick_reactions?: string[] | null
          theme?: string | null
          updated_at?: string
          user_id: string
        }
        Update: {
          conversation_id?: string
          created_at?: string
          id?: string
          nickname?: string | null
          quick_reactions?: string[] | null
          theme?: string | null
          updated_at?: string
          user_id?: string
        }
        Relationships: []
      }
      circle_invitations: {
        Row: {
          circle_id: string
          created_at: string
          id: string
          invited_by: string
          invited_user_id: string
          responded_at: string | null
          status: string
        }
        ComputedFields: never
        Insert: {
          circle_id: string
          created_at?: string
          id?: string
          invited_by: string
          invited_user_id: string
          responded_at?: string | null
          status?: string
        }
        Update: {
          circle_id?: string
          created_at?: string
          id?: string
          invited_by?: string
          invited_user_id?: string
          responded_at?: string | null
          status?: string
        }
        Relationships: [
          {
            foreignKeyName: "circle_invitations_circle_id_fkey"
            columns: ["circle_id"]
            isOneToOne: false
            referencedRelation: "community_groups"
            referencedColumns: ["id"]
          },
        ]
      }
      circle_post_bookmarks: {
        Row: {
          created_at: string
          post_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          post_id: string
          user_id: string
        }
        Update: {
          created_at?: string
          post_id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "circle_post_bookmarks_post_id_fkey"
            columns: ["post_id"]
            isOneToOne: false
            referencedRelation: "community_group_posts"
            referencedColumns: ["id"]
          },
        ]
      }
      circle_post_comments: {
        Row: {
          content: string
          created_at: string
          id: string
          post_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          content: string
          created_at?: string
          id?: string
          post_id: string
          user_id: string
        }
        Update: {
          content?: string
          created_at?: string
          id?: string
          post_id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "circle_post_comments_post_id_fkey"
            columns: ["post_id"]
            isOneToOne: false
            referencedRelation: "community_group_posts"
            referencedColumns: ["id"]
          },
        ]
      }
      circle_post_likes: {
        Row: {
          created_at: string
          id: string
          post_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          post_id: string
          user_id: string
        }
        Update: {
          created_at?: string
          id?: string
          post_id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "circle_post_likes_post_id_fkey"
            columns: ["post_id"]
            isOneToOne: false
            referencedRelation: "community_group_posts"
            referencedColumns: ["id"]
          },
        ]
      }
      close_friends: {
        Row: {
          created_at: string
          friend_id: string
          owner_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          friend_id: string
          owner_id: string
        }
        Update: {
          created_at?: string
          friend_id?: string
          owner_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "close_friends_friend_id_fkey"
            columns: ["friend_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "close_friends_owner_id_fkey"
            columns: ["owner_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      comment_reactions: {
        Row: {
          comment_id: string
          created_at: string | null
          id: string
          reaction: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          comment_id: string
          created_at?: string | null
          id?: string
          reaction?: string
          user_id: string
        }
        Update: {
          comment_id?: string
          created_at?: string | null
          id?: string
          reaction?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "comment_reactions_comment_id_fkey"
            columns: ["comment_id"]
            isOneToOne: false
            referencedRelation: "comments"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "comment_reactions_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      comments: {
        Row: {
          content: string
          created_at: string
          id: string
          mentioned_user_id: string | null
          parent_id: string | null
          post_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          content: string
          created_at?: string
          id?: string
          mentioned_user_id?: string | null
          parent_id?: string | null
          post_id: string
          user_id: string
        }
        Update: {
          content?: string
          created_at?: string
          id?: string
          mentioned_user_id?: string | null
          parent_id?: string | null
          post_id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "comments_mentioned_user_id_fkey"
            columns: ["mentioned_user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "comments_parent_id_fkey"
            columns: ["parent_id"]
            isOneToOne: false
            referencedRelation: "comments"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "comments_post_id_fkey"
            columns: ["post_id"]
            isOneToOne: false
            referencedRelation: "posts"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "comments_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      community_group_members: {
        Row: {
          group_id: string
          id: string
          joined_at: string | null
          role: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          group_id: string
          id?: string
          joined_at?: string | null
          role?: string
          user_id: string
        }
        Update: {
          group_id?: string
          id?: string
          joined_at?: string | null
          role?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "community_group_members_group_id_fkey"
            columns: ["group_id"]
            isOneToOne: false
            referencedRelation: "community_groups"
            referencedColumns: ["id"]
          },
        ]
      }
      community_group_posts: {
        Row: {
          caption: string | null
          comments_count: number | null
          created_at: string | null
          group_id: string
          id: string
          is_pinned: boolean | null
          likes_count: number | null
          media_type: string | null
          media_url: string | null
          updated_at: string | null
          user_id: string
        }
        ComputedFields: never
        Insert: {
          caption?: string | null
          comments_count?: number | null
          created_at?: string | null
          group_id: string
          id?: string
          is_pinned?: boolean | null
          likes_count?: number | null
          media_type?: string | null
          media_url?: string | null
          updated_at?: string | null
          user_id: string
        }
        Update: {
          caption?: string | null
          comments_count?: number | null
          created_at?: string | null
          group_id?: string
          id?: string
          is_pinned?: boolean | null
          likes_count?: number | null
          media_type?: string | null
          media_url?: string | null
          updated_at?: string | null
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "community_group_posts_group_id_fkey"
            columns: ["group_id"]
            isOneToOne: false
            referencedRelation: "community_groups"
            referencedColumns: ["id"]
          },
        ]
      }
      community_groups: {
        Row: {
          banner_url: string | null
          category: string | null
          created_at: string | null
          created_by: string
          description: string | null
          id: string
          logo_url: string | null
          members_count: number | null
          name: string
          posts_count: number | null
          privacy: string
          updated_at: string | null
        }
        ComputedFields: never
        Insert: {
          banner_url?: string | null
          category?: string | null
          created_at?: string | null
          created_by: string
          description?: string | null
          id?: string
          logo_url?: string | null
          members_count?: number | null
          name: string
          posts_count?: number | null
          privacy?: string
          updated_at?: string | null
        }
        Update: {
          banner_url?: string | null
          category?: string | null
          created_at?: string | null
          created_by?: string
          description?: string | null
          id?: string
          logo_url?: string | null
          members_count?: number | null
          name?: string
          posts_count?: number | null
          privacy?: string
          updated_at?: string | null
        }
        Relationships: []
      }
      conversation_participants: {
        Row: {
          conversation_id: string
          id: string
          joined_at: string
          last_read_at: string | null
          user_id: string
        }
        ComputedFields: never
        Insert: {
          conversation_id: string
          id?: string
          joined_at?: string
          last_read_at?: string | null
          user_id: string
        }
        Update: {
          conversation_id?: string
          id?: string
          joined_at?: string
          last_read_at?: string | null
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "conversation_participants_conversation_id_fkey"
            columns: ["conversation_id"]
            isOneToOne: false
            referencedRelation: "conversations"
            referencedColumns: ["id"]
          },
        ]
      }
      conversations: {
        Row: {
          created_at: string
          id: string
          pinned_message_id: string | null
          updated_at: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          pinned_message_id?: string | null
          updated_at?: string
        }
        Update: {
          created_at?: string
          id?: string
          pinned_message_id?: string | null
          updated_at?: string
        }
        Relationships: []
      }
      feed_events: {
        Row: {
          author_id: string | null
          created_at: string
          event_type: string
          id: string
          post_id: string | null
          user_id: string
          value: number
        }
        ComputedFields: never
        Insert: {
          author_id?: string | null
          created_at?: string
          event_type: string
          id?: string
          post_id?: string | null
          user_id: string
          value?: number
        }
        Update: {
          author_id?: string | null
          created_at?: string
          event_type?: string
          id?: string
          post_id?: string | null
          user_id?: string
          value?: number
        }
        Relationships: []
      }
      friend_requests: {
        Row: {
          created_at: string | null
          from_user_id: string
          id: string
          status: string | null
          to_user_id: string
          updated_at: string | null
        }
        ComputedFields: never
        Insert: {
          created_at?: string | null
          from_user_id: string
          id?: string
          status?: string | null
          to_user_id: string
          updated_at?: string | null
        }
        Update: {
          created_at?: string | null
          from_user_id?: string
          id?: string
          status?: string | null
          to_user_id?: string
          updated_at?: string | null
        }
        Relationships: [
          {
            foreignKeyName: "friend_requests_from_user_id_fkey"
            columns: ["from_user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "friend_requests_to_user_id_fkey"
            columns: ["to_user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      friendships: {
        Row: {
          created_at: string | null
          friend_id: string
          id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string | null
          friend_id: string
          id?: string
          user_id: string
        }
        Update: {
          created_at?: string | null
          friend_id?: string
          id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "friendships_friend_id_fkey"
            columns: ["friend_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "friendships_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      likes: {
        Row: {
          created_at: string
          id: string
          post_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          post_id: string
          user_id: string
        }
        Update: {
          created_at?: string
          id?: string
          post_id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "likes_post_id_fkey"
            columns: ["post_id"]
            isOneToOne: false
            referencedRelation: "posts"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "likes_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      message_reactions: {
        Row: {
          created_at: string | null
          id: string
          message_id: string
          reaction: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string | null
          id?: string
          message_id: string
          reaction: string
          user_id: string
        }
        Update: {
          created_at?: string | null
          id?: string
          message_id?: string
          reaction?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "message_reactions_message_id_fkey"
            columns: ["message_id"]
            isOneToOne: false
            referencedRelation: "messages"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "message_reactions_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      messages: {
        Row: {
          call_duration: number | null
          call_status: string | null
          call_type: string | null
          content: string | null
          conversation_id: string
          created_at: string
          edited_at: string | null
          id: string
          is_deleted: boolean | null
          is_pinned: boolean | null
          is_read: boolean | null
          media_type: string | null
          media_url: string | null
          message_type: string
          reply_to_id: string | null
          reply_to_story_id: string | null
          sender_id: string
        }
        ComputedFields: never
        Insert: {
          call_duration?: number | null
          call_status?: string | null
          call_type?: string | null
          content?: string | null
          conversation_id: string
          created_at?: string
          edited_at?: string | null
          id?: string
          is_deleted?: boolean | null
          is_pinned?: boolean | null
          is_read?: boolean | null
          media_type?: string | null
          media_url?: string | null
          message_type?: string
          reply_to_id?: string | null
          reply_to_story_id?: string | null
          sender_id: string
        }
        Update: {
          call_duration?: number | null
          call_status?: string | null
          call_type?: string | null
          content?: string | null
          conversation_id?: string
          created_at?: string
          edited_at?: string | null
          id?: string
          is_deleted?: boolean | null
          is_pinned?: boolean | null
          is_read?: boolean | null
          media_type?: string | null
          media_url?: string | null
          message_type?: string
          reply_to_id?: string | null
          reply_to_story_id?: string | null
          sender_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "messages_conversation_id_fkey"
            columns: ["conversation_id"]
            isOneToOne: false
            referencedRelation: "conversations"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "messages_reply_to_id_fkey"
            columns: ["reply_to_id"]
            isOneToOne: false
            referencedRelation: "messages"
            referencedColumns: ["id"]
          },
        ]
      }
      nitro_permanent_unlocks: {
        Row: {
          created_at: string | null
          unlocked_at: string | null
          unlocked_via: string | null
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string | null
          unlocked_at?: string | null
          unlocked_via?: string | null
          user_id: string
        }
        Update: {
          created_at?: string | null
          unlocked_at?: string | null
          unlocked_via?: string | null
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "nitro_permanent_unlocks_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: true
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      nitro_trials: {
        Row: {
          code: string
          created_at: string | null
          expires_at: string
          is_expired: boolean | null
          previous_cover_url: string | null
          previous_theme: string | null
          started_at: string | null
          user_id: string
        }
        ComputedFields: never
        Insert: {
          code?: string
          created_at?: string | null
          expires_at: string
          is_expired?: boolean | null
          previous_cover_url?: string | null
          previous_theme?: string | null
          started_at?: string | null
          user_id: string
        }
        Update: {
          code?: string
          created_at?: string | null
          expires_at?: string
          is_expired?: boolean | null
          previous_cover_url?: string | null
          previous_theme?: string | null
          started_at?: string | null
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "nitro_trials_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: true
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      note_mutes: {
        Row: {
          created_at: string
          id: string
          muted_user_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          muted_user_id: string
          user_id: string
        }
        Update: {
          created_at?: string
          id?: string
          muted_user_id?: string
          user_id?: string
        }
        Relationships: []
      }
      note_reactions: {
        Row: {
          created_at: string
          emoji: string
          id: string
          note_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          emoji: string
          id?: string
          note_id: string
          user_id: string
        }
        Update: {
          created_at?: string
          emoji?: string
          id?: string
          note_id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "note_reactions_note_id_fkey"
            columns: ["note_id"]
            isOneToOne: false
            referencedRelation: "user_notes"
            referencedColumns: ["id"]
          },
        ]
      }
      notification_push_claims: {
        Row: {
          claimed_at: string
          notification_id: string
        }
        ComputedFields: never
        Insert: {
          claimed_at?: string
          notification_id: string
        }
        Update: {
          claimed_at?: string
          notification_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "notification_push_claims_notification_id_fkey"
            columns: ["notification_id"]
            isOneToOne: true
            referencedRelation: "notifications"
            referencedColumns: ["id"]
          },
        ]
      }
      notification_push_dispatch_nonces: {
        Row: {
          consumed_at: string
          nonce: string
        }
        ComputedFields: never
        Insert: {
          consumed_at?: string
          nonce: string
        }
        Update: {
          consumed_at?: string
          nonce?: string
        }
        Relationships: []
      }
      notification_push_jobs: {
        Row: {
          attempts: number
          completed_at: string | null
          lease_until: string | null
          next_attempt_at: string
          notification_id: string
          queued_at: string
          result_code: string | null
          state: string
        }
        ComputedFields: never
        Insert: {
          attempts?: number
          completed_at?: string | null
          lease_until?: string | null
          next_attempt_at?: string
          notification_id: string
          queued_at?: string
          result_code?: string | null
          state?: string
        }
        Update: {
          attempts?: number
          completed_at?: string | null
          lease_until?: string | null
          next_attempt_at?: string
          notification_id?: string
          queued_at?: string
          result_code?: string | null
          state?: string
        }
        Relationships: [
          {
            foreignKeyName: "notification_push_jobs_notification_id_fkey"
            columns: ["notification_id"]
            isOneToOne: true
            referencedRelation: "notifications"
            referencedColumns: ["id"]
          },
        ]
      }
      notifications: {
        Row: {
          action_url: string | null
          created_at: string | null
          from_user_id: string | null
          id: string
          is_read: boolean | null
          message: string
          title: string
          type: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          action_url?: string | null
          created_at?: string | null
          from_user_id?: string | null
          id?: string
          is_read?: boolean | null
          message: string
          title: string
          type: string
          user_id: string
        }
        Update: {
          action_url?: string | null
          created_at?: string | null
          from_user_id?: string | null
          id?: string
          is_read?: boolean | null
          message?: string
          title?: string
          type?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "notifications_from_user_id_fkey"
            columns: ["from_user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      page_members: {
        Row: {
          id: string
          joined_at: string | null
          page_id: string
          role: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          id?: string
          joined_at?: string | null
          page_id: string
          role?: string
          user_id: string
        }
        Update: {
          id?: string
          joined_at?: string | null
          page_id?: string
          role?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "page_members_page_id_fkey"
            columns: ["page_id"]
            isOneToOne: false
            referencedRelation: "pages"
            referencedColumns: ["id"]
          },
        ]
      }
      page_posts: {
        Row: {
          caption: string | null
          comments_count: number | null
          created_at: string | null
          id: string
          likes_count: number | null
          media_type: string | null
          media_url: string | null
          page_id: string
          updated_at: string | null
        }
        ComputedFields: never
        Insert: {
          caption?: string | null
          comments_count?: number | null
          created_at?: string | null
          id?: string
          likes_count?: number | null
          media_type?: string | null
          media_url?: string | null
          page_id: string
          updated_at?: string | null
        }
        Update: {
          caption?: string | null
          comments_count?: number | null
          created_at?: string | null
          id?: string
          likes_count?: number | null
          media_type?: string | null
          media_url?: string | null
          page_id?: string
          updated_at?: string | null
        }
        Relationships: [
          {
            foreignKeyName: "page_posts_page_id_fkey"
            columns: ["page_id"]
            isOneToOne: false
            referencedRelation: "pages"
            referencedColumns: ["id"]
          },
        ]
      }
      pages: {
        Row: {
          banner_url: string | null
          category: string | null
          created_at: string | null
          created_by: string
          description: string | null
          followers_count: number | null
          id: string
          logo_url: string | null
          name: string
          posts_count: number | null
          privacy: string
          updated_at: string | null
        }
        ComputedFields: never
        Insert: {
          banner_url?: string | null
          category?: string | null
          created_at?: string | null
          created_by: string
          description?: string | null
          followers_count?: number | null
          id?: string
          logo_url?: string | null
          name: string
          posts_count?: number | null
          privacy?: string
          updated_at?: string | null
        }
        Update: {
          banner_url?: string | null
          category?: string | null
          created_at?: string | null
          created_by?: string
          description?: string | null
          followers_count?: number | null
          id?: string
          logo_url?: string | null
          name?: string
          posts_count?: number | null
          privacy?: string
          updated_at?: string | null
        }
        Relationships: []
      }
      pinned_posts: {
        Row: {
          created_at: string
          display_order: number
          id: string
          post_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          display_order?: number
          id?: string
          post_id: string
          user_id: string
        }
        Update: {
          created_at?: string
          display_order?: number
          id?: string
          post_id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "pinned_posts_post_id_fkey"
            columns: ["post_id"]
            isOneToOne: false
            referencedRelation: "posts"
            referencedColumns: ["id"]
          },
        ]
      }
      post_media: {
        Row: {
          created_at: string
          display_order: number
          id: string
          media_type: string
          media_url: string
          post_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          display_order?: number
          id?: string
          media_type: string
          media_url: string
          post_id: string
        }
        Update: {
          created_at?: string
          display_order?: number
          id?: string
          media_type?: string
          media_url?: string
          post_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "post_media_post_id_fkey"
            columns: ["post_id"]
            isOneToOne: false
            referencedRelation: "posts"
            referencedColumns: ["id"]
          },
        ]
      }
      post_rankings: {
        Row: {
          engagement_score: number
          post_id: string
          quality_score: number
          trending_score: number
          updated_at: string
        }
        ComputedFields: never
        Insert: {
          engagement_score?: number
          post_id: string
          quality_score?: number
          trending_score?: number
          updated_at?: string
        }
        Update: {
          engagement_score?: number
          post_id?: string
          quality_score?: number
          trending_score?: number
          updated_at?: string
        }
        Relationships: [
          {
            foreignKeyName: "post_rankings_post_id_fkey"
            columns: ["post_id"]
            isOneToOne: true
            referencedRelation: "posts"
            referencedColumns: ["id"]
          },
        ]
      }
      post_reactions: {
        Row: {
          created_at: string
          id: string
          post_id: string
          reaction: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          post_id: string
          reaction?: string
          user_id: string
        }
        Update: {
          created_at?: string
          id?: string
          post_id?: string
          reaction?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "post_reactions_post_id_fkey"
            columns: ["post_id"]
            isOneToOne: false
            referencedRelation: "posts"
            referencedColumns: ["id"]
          },
        ]
      }
      post_views: {
        Row: {
          id: string
          post_id: string
          user_id: string
          viewed_at: string
        }
        ComputedFields: never
        Insert: {
          id?: string
          post_id: string
          user_id: string
          viewed_at?: string
        }
        Update: {
          id?: string
          post_id?: string
          user_id?: string
          viewed_at?: string
        }
        Relationships: [
          {
            foreignKeyName: "post_views_post_id_fkey"
            columns: ["post_id"]
            isOneToOne: false
            referencedRelation: "posts"
            referencedColumns: ["id"]
          },
        ]
      }
      posts: {
        Row: {
          archived_at: string | null
          caption: string | null
          circle_id: string | null
          comments_count: number | null
          created_at: string
          engagement_score: number
          id: string
          is_archived: boolean
          is_reel: boolean | null
          likes_count: number | null
          media_type: string | null
          media_url: string | null
          pinned_comment_id: string | null
          topic_tags: string[]
          updated_at: string
          user_id: string
          views_count: number | null
          visibility: string
        }
        ComputedFields: never
        Insert: {
          archived_at?: string | null
          caption?: string | null
          circle_id?: string | null
          comments_count?: number | null
          created_at?: string
          engagement_score?: number
          id?: string
          is_archived?: boolean
          is_reel?: boolean | null
          likes_count?: number | null
          media_type?: string | null
          media_url?: string | null
          pinned_comment_id?: string | null
          topic_tags?: string[]
          updated_at?: string
          user_id: string
          views_count?: number | null
          visibility?: string
        }
        Update: {
          archived_at?: string | null
          caption?: string | null
          circle_id?: string | null
          comments_count?: number | null
          created_at?: string
          engagement_score?: number
          id?: string
          is_archived?: boolean
          is_reel?: boolean | null
          likes_count?: number | null
          media_type?: string | null
          media_url?: string | null
          pinned_comment_id?: string | null
          topic_tags?: string[]
          updated_at?: string
          user_id?: string
          views_count?: number | null
          visibility?: string
        }
        Relationships: [
          {
            foreignKeyName: "posts_pinned_comment_id_fkey"
            columns: ["pinned_comment_id"]
            isOneToOne: false
            referencedRelation: "comments"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "posts_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      profiles: {
        Row: {
          account_type: string | null
          auth_provider: string | null
          avatar_url: string | null
          bio: string | null
          can_create_groups: boolean | null
          country: string | null
          cover_photo_url: string | null
          created_at: string
          date_of_birth: string | null
          display_name: string | null
          followers_count: number | null
          following_count: number | null
          id: string
          is_suspended: boolean | null
          is_verified: boolean
          messaging_disabled: boolean | null
          nitro_cover_url: string | null
          phone_number: string | null
          posting_disabled: boolean | null
          profile_theme: string | null
          social_links: NonNullable<Json>
          suspended_until: string | null
          suspension_reason: string | null
          updated_at: string
          username: string
        }
        ComputedFields: never
        Insert: {
          account_type?: string | null
          auth_provider?: string | null
          avatar_url?: string | null
          bio?: string | null
          can_create_groups?: boolean | null
          country?: string | null
          cover_photo_url?: string | null
          created_at?: string
          date_of_birth?: string | null
          display_name?: string | null
          followers_count?: number | null
          following_count?: number | null
          id: string
          is_suspended?: boolean | null
          is_verified?: boolean
          messaging_disabled?: boolean | null
          nitro_cover_url?: string | null
          phone_number?: string | null
          posting_disabled?: boolean | null
          profile_theme?: string | null
          social_links?: NonNullable<Json>
          suspended_until?: string | null
          suspension_reason?: string | null
          updated_at?: string
          username: string
        }
        Update: {
          account_type?: string | null
          auth_provider?: string | null
          avatar_url?: string | null
          bio?: string | null
          can_create_groups?: boolean | null
          country?: string | null
          cover_photo_url?: string | null
          created_at?: string
          date_of_birth?: string | null
          display_name?: string | null
          followers_count?: number | null
          following_count?: number | null
          id?: string
          is_suspended?: boolean | null
          is_verified?: boolean
          messaging_disabled?: boolean | null
          nitro_cover_url?: string | null
          phone_number?: string | null
          posting_disabled?: boolean | null
          profile_theme?: string | null
          social_links?: NonNullable<Json>
          suspended_until?: string | null
          suspension_reason?: string | null
          updated_at?: string
          username?: string
        }
        Relationships: []
      }
      push_subscriptions: {
        Row: {
          auth: string
          created_at: string
          endpoint: string
          id: string
          p256dh: string
          updated_at: string
          user_agent: string | null
          user_id: string
        }
        ComputedFields: never
        Insert: {
          auth: string
          created_at?: string
          endpoint: string
          id?: string
          p256dh: string
          updated_at?: string
          user_agent?: string | null
          user_id: string
        }
        Update: {
          auth?: string
          created_at?: string
          endpoint?: string
          id?: string
          p256dh?: string
          updated_at?: string
          user_agent?: string | null
          user_id?: string
        }
        Relationships: []
      }
      reports: {
        Row: {
          admin_notes: string | null
          created_at: string
          description: string | null
          id: string
          report_type: string
          reported_comment_id: string | null
          reported_post_id: string | null
          reported_user_id: string | null
          reporter_id: string
          status: string
          updated_at: string
        }
        ComputedFields: never
        Insert: {
          admin_notes?: string | null
          created_at?: string
          description?: string | null
          id?: string
          report_type: string
          reported_comment_id?: string | null
          reported_post_id?: string | null
          reported_user_id?: string | null
          reporter_id: string
          status?: string
          updated_at?: string
        }
        Update: {
          admin_notes?: string | null
          created_at?: string
          description?: string | null
          id?: string
          report_type?: string
          reported_comment_id?: string | null
          reported_post_id?: string | null
          reported_user_id?: string | null
          reporter_id?: string
          status?: string
          updated_at?: string
        }
        Relationships: [
          {
            foreignKeyName: "reports_reported_comment_id_fkey"
            columns: ["reported_comment_id"]
            isOneToOne: false
            referencedRelation: "comments"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "reports_reported_post_id_fkey"
            columns: ["reported_post_id"]
            isOneToOne: false
            referencedRelation: "posts"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "reports_reported_user_id_fkey"
            columns: ["reported_user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      saved_posts: {
        Row: {
          created_at: string | null
          id: string
          post_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string | null
          id?: string
          post_id: string
          user_id: string
        }
        Update: {
          created_at?: string | null
          id?: string
          post_id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "saved_posts_post_id_fkey"
            columns: ["post_id"]
            isOneToOne: false
            referencedRelation: "posts"
            referencedColumns: ["id"]
          },
        ]
      }
      stories: {
        Row: {
          created_at: string
          expires_at: string
          filter_name: string | null
          id: string
          is_archived: boolean
          media_type: string
          media_url: string
          sticker_data: Json | null
          text_overlay: string | null
          text_style: Json | null
          user_id: string
          views_count: number | null
          visibility: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          expires_at?: string
          filter_name?: string | null
          id?: string
          is_archived?: boolean
          media_type: string
          media_url: string
          sticker_data?: Json | null
          text_overlay?: string | null
          text_style?: Json | null
          user_id: string
          views_count?: number | null
          visibility: string
        }
        Update: {
          created_at?: string
          expires_at?: string
          filter_name?: string | null
          id?: string
          is_archived?: boolean
          media_type?: string
          media_url?: string
          sticker_data?: Json | null
          text_overlay?: string | null
          text_style?: Json | null
          user_id?: string
          views_count?: number | null
          visibility?: string
        }
        Relationships: [
          {
            foreignKeyName: "stories_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      story_highlight_items: {
        Row: {
          added_at: string
          display_order: number
          highlight_id: string
          id: string
          story_id: string
        }
        ComputedFields: never
        Insert: {
          added_at?: string
          display_order?: number
          highlight_id: string
          id?: string
          story_id: string
        }
        Update: {
          added_at?: string
          display_order?: number
          highlight_id?: string
          id?: string
          story_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "story_highlight_items_highlight_id_fkey"
            columns: ["highlight_id"]
            isOneToOne: false
            referencedRelation: "story_highlights"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "story_highlight_items_story_id_fkey"
            columns: ["story_id"]
            isOneToOne: false
            referencedRelation: "stories"
            referencedColumns: ["id"]
          },
        ]
      }
      story_highlights: {
        Row: {
          cover_url: string | null
          created_at: string
          display_order: number
          id: string
          name: string
          updated_at: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          cover_url?: string | null
          created_at?: string
          display_order?: number
          id?: string
          name: string
          updated_at?: string
          user_id: string
        }
        Update: {
          cover_url?: string | null
          created_at?: string
          display_order?: number
          id?: string
          name?: string
          updated_at?: string
          user_id?: string
        }
        Relationships: []
      }
      story_poll_votes: {
        Row: {
          created_at: string
          id: string
          option_index: number
          sticker_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          option_index: number
          sticker_id: string
          user_id: string
        }
        Update: {
          created_at?: string
          id?: string
          option_index?: number
          sticker_id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "story_poll_votes_sticker_id_fkey"
            columns: ["sticker_id"]
            isOneToOne: false
            referencedRelation: "story_stickers"
            referencedColumns: ["id"]
          },
        ]
      }
      story_question_responses: {
        Row: {
          created_at: string
          id: string
          response: string
          sticker_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          response: string
          sticker_id: string
          user_id: string
        }
        Update: {
          created_at?: string
          id?: string
          response?: string
          sticker_id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "story_question_responses_sticker_id_fkey"
            columns: ["sticker_id"]
            isOneToOne: false
            referencedRelation: "story_stickers"
            referencedColumns: ["id"]
          },
        ]
      }
      story_reactions: {
        Row: {
          created_at: string
          id: string
          reaction: string
          story_id: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          reaction?: string
          story_id: string
          user_id: string
        }
        Update: {
          created_at?: string
          id?: string
          reaction?: string
          story_id?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "story_reactions_story_id_fkey"
            columns: ["story_id"]
            isOneToOne: false
            referencedRelation: "stories"
            referencedColumns: ["id"]
          },
        ]
      }
      story_stickers: {
        Row: {
          created_at: string
          data: NonNullable<Json>
          id: string
          position_x: number
          position_y: number
          rotation: number
          scale: number
          sticker_type: string
          story_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          data?: NonNullable<Json>
          id?: string
          position_x?: number
          position_y?: number
          rotation?: number
          scale?: number
          sticker_type: string
          story_id: string
        }
        Update: {
          created_at?: string
          data?: NonNullable<Json>
          id?: string
          position_x?: number
          position_y?: number
          rotation?: number
          scale?: number
          sticker_type?: string
          story_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "story_stickers_story_id_fkey"
            columns: ["story_id"]
            isOneToOne: false
            referencedRelation: "stories"
            referencedColumns: ["id"]
          },
        ]
      }
      story_views: {
        Row: {
          id: string
          story_id: string
          viewed_at: string
          viewer_id: string
        }
        ComputedFields: never
        Insert: {
          id?: string
          story_id: string
          viewed_at?: string
          viewer_id: string
        }
        Update: {
          id?: string
          story_id?: string
          viewed_at?: string
          viewer_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "story_views_story_id_fkey"
            columns: ["story_id"]
            isOneToOne: false
            referencedRelation: "stories"
            referencedColumns: ["id"]
          },
        ]
      }
      support_tickets: {
        Row: {
          admin_response: string | null
          category: string
          created_at: string
          description: string
          id: string
          status: string
          subject: string
          updated_at: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          admin_response?: string | null
          category: string
          created_at?: string
          description: string
          id?: string
          status?: string
          subject: string
          updated_at?: string
          user_id: string
        }
        Update: {
          admin_response?: string | null
          category?: string
          created_at?: string
          description?: string
          id?: string
          status?: string
          subject?: string
          updated_at?: string
          user_id?: string
        }
        Relationships: []
      }
      user_content_feedback: {
        Row: {
          author_id: string | null
          created_at: string
          feedback_type: string
          id: string
          post_id: string | null
          user_id: string
        }
        ComputedFields: never
        Insert: {
          author_id?: string | null
          created_at?: string
          feedback_type: string
          id?: string
          post_id?: string | null
          user_id: string
        }
        Update: {
          author_id?: string | null
          created_at?: string
          feedback_type?: string
          id?: string
          post_id?: string | null
          user_id?: string
        }
        Relationships: []
      }
      user_devices: {
        Row: {
          created_at: string
          device_id: string
          device_name: string | null
          id: string
          ip_address: string | null
          is_active: boolean
          last_seen_at: string
          user_agent: string | null
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          device_id: string
          device_name?: string | null
          id?: string
          ip_address?: string | null
          is_active?: boolean
          last_seen_at?: string
          user_agent?: string | null
          user_id: string
        }
        Update: {
          created_at?: string
          device_id?: string
          device_name?: string | null
          id?: string
          ip_address?: string | null
          is_active?: boolean
          last_seen_at?: string
          user_agent?: string | null
          user_id?: string
        }
        Relationships: []
      }
      user_interests: {
        Row: {
          created_at: string
          id: string
          interaction_count: number
          interest_score: number
          last_interaction_at: string
          topic: string
          updated_at: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          interaction_count?: number
          interest_score?: number
          last_interaction_at?: string
          topic: string
          updated_at?: string
          user_id: string
        }
        Update: {
          created_at?: string
          id?: string
          interaction_count?: number
          interest_score?: number
          last_interaction_at?: string
          topic?: string
          updated_at?: string
          user_id?: string
        }
        Relationships: []
      }
      user_notes: {
        Row: {
          audience: string
          content: string
          created_at: string
          emoji: string | null
          expires_at: string
          id: string
          music: string | null
          user_id: string
        }
        ComputedFields: never
        Insert: {
          audience?: string
          content: string
          created_at?: string
          emoji?: string | null
          expires_at?: string
          id?: string
          music?: string | null
          user_id: string
        }
        Update: {
          audience?: string
          content?: string
          created_at?: string
          emoji?: string | null
          expires_at?: string
          id?: string
          music?: string | null
          user_id?: string
        }
        Relationships: []
      }
      user_relationship_scores: {
        Row: {
          circle_score: number
          comment_score: number
          created_at: string
          id: string
          last_interaction_at: string | null
          message_score: number
          reaction_score: number
          related_user_id: string
          relationship_score: number
          updated_at: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          circle_score?: number
          comment_score?: number
          created_at?: string
          id?: string
          last_interaction_at?: string | null
          message_score?: number
          reaction_score?: number
          related_user_id: string
          relationship_score?: number
          updated_at?: string
          user_id: string
        }
        Update: {
          circle_score?: number
          comment_score?: number
          created_at?: string
          id?: string
          last_interaction_at?: string | null
          message_score?: number
          reaction_score?: number
          related_user_id?: string
          relationship_score?: number
          updated_at?: string
          user_id?: string
        }
        Relationships: []
      }
      user_roles: {
        Row: {
          created_at: string | null
          id: string
          role: Database["public"]["Enums"]["app_role"]
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string | null
          id?: string
          role?: Database["public"]["Enums"]["app_role"]
          user_id: string
        }
        Update: {
          created_at?: string | null
          id?: string
          role?: Database["public"]["Enums"]["app_role"]
          user_id?: string
        }
        Relationships: []
      }
      user_settings: {
        Row: {
          created_at: string | null
          email_notifications: boolean | null
          id: string
          language: string | null
          notifications_enabled: boolean | null
          theme: string | null
          two_factor_enabled: boolean | null
          updated_at: string | null
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string | null
          email_notifications?: boolean | null
          id?: string
          language?: string | null
          notifications_enabled?: boolean | null
          theme?: string | null
          two_factor_enabled?: boolean | null
          updated_at?: string | null
          user_id: string
        }
        Update: {
          created_at?: string | null
          email_notifications?: boolean | null
          id?: string
          language?: string | null
          notifications_enabled?: boolean | null
          theme?: string | null
          two_factor_enabled?: boolean | null
          updated_at?: string | null
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "user_settings_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: true
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      user_status: {
        Row: {
          is_online: boolean
          last_seen: string
          typing_in_conversation: string | null
          updated_at: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          is_online?: boolean
          last_seen?: string
          typing_in_conversation?: string | null
          updated_at?: string
          user_id: string
        }
        Update: {
          is_online?: boolean
          last_seen?: string
          typing_in_conversation?: string | null
          updated_at?: string
          user_id?: string
        }
        Relationships: []
      }
      vault_shares: {
        Row: {
          caption: string | null
          created_at: string
          id: string
          image_url: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          caption?: string | null
          created_at?: string
          id?: string
          image_url: string
          user_id: string
        }
        Update: {
          caption?: string | null
          created_at?: string
          id?: string
          image_url?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "vault_shares_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: false
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
      verification_requests: {
        Row: {
          admin_notes: string | null
          created_at: string | null
          email: string
          full_name: string
          id: string
          id_document_url: string | null
          status: string | null
          updated_at: string | null
          user_id: string
        }
        ComputedFields: never
        Insert: {
          admin_notes?: string | null
          created_at?: string | null
          email: string
          full_name: string
          id?: string
          id_document_url?: string | null
          status?: string | null
          updated_at?: string | null
          user_id: string
        }
        Update: {
          admin_notes?: string | null
          created_at?: string | null
          email?: string
          full_name?: string
          id?: string
          id_document_url?: string | null
          status?: string | null
          updated_at?: string | null
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "verification_requests_user_id_fkey"
            columns: ["user_id"]
            isOneToOne: true
            referencedRelation: "profiles"
            referencedColumns: ["id"]
          },
        ]
      }
    }
    Views: {
      [_ in never]: never
    }
    Functions: {
      add_call_invite_ice: {
        Args: { p_call_id: string; p_candidate: Json }
        Returns: string
      }
      admin_account_action: {
        Args: {
          p_action: string
          p_days?: number
          p_reason: string
          p_user_id: string
        }
        Returns: undefined
      }
      admin_change_role: {
        Args: {
          p_add: boolean
          p_reason: string
          p_role: Database["public"]["Enums"]["app_role"]
          p_user_id: string
        }
        Returns: undefined
      }
      admin_operations_snapshot: {
        Args: Record<PropertyKey, never>
        Returns: Json
      }
      admin_process_verification: {
        Args: { p_approved: boolean; p_notes: string; p_request_id: string }
        Returns: undefined
      }
      admin_resolve_report: {
        Args: { p_notes: string; p_report_id: string; p_status: string }
        Returns: undefined
      }
      admin_respond_to_support: {
        Args: { p_response: string; p_status: string; p_ticket_id: string }
        Returns: undefined
      }
      admin_set_operational_setting: {
        Args: { p_enabled: boolean; p_key: string; p_reason: string }
        Returns: undefined
      }
      anniversary_capsule: { Args: { p_message?: string }; Returns: Json }
      anniversary_wrapped: { Args: Record<PropertyKey, never>; Returns: Json }
      claim_anniversary_collectible: {
        Args: { p_badge: string }
        Returns: undefined
      }
      claim_notification_push_jobs: {
        Args: {
          p_actor?: string
          p_dispatch_token?: string
          p_limit?: number
          p_notification_ids?: string[]
        }
        Returns: {
          action_url: string
          attempt: number
          message: string
          notification_id: string
          notification_type: string
          recipient_id: string
          sender_id: string
          title: string
        }[]
      }
      claim_notification_push_jobs_internal: {
        Args: {
          p_actor?: string
          p_dispatch_token?: string
          p_limit?: number
          p_notification_ids?: string[]
        }
        Returns: {
          action_url: string
          attempt: number
          message: string
          notification_id: string
          notification_type: string
          recipient_id: string
          sender_id: string
          title: string
        }[]
      }
      create_call_invite: {
        Args: {
          p_call_type: string
          p_conversation_id?: string
          p_id: string
          p_offer: Json
          p_receiver_id: string
        }
        Returns: {
          answer: Json | null
          call_type: string
          caller_id: string
          conversation_id: string
          created_at: string
          duration: number | null
          expires_at: string
          id: string
          offer: Json | null
          receiver_id: string
          status: string
          updated_at: string
        }
        SetofOptions: {
          from: "*"
          to: "call_invites"
          isOneToOne: true
          isSetofReturn: false
        }
      }
      create_notification: {
        Args: {
          p_action_url?: string
          p_from_user_id: string
          p_message: string
          p_title: string
          p_type: string
          p_user_id: string
        }
        Returns: string
      }
      delete_expired_stories: {
        Args: Record<PropertyKey, never>
        Returns: undefined
      }
      finish_notification_push_job: {
        Args: {
          p_attempt: number
          p_notification_id: string
          p_result_code: string
          p_retry: boolean
        }
        Returns: boolean
      }
      get_my_report_receipts: {
        Args: Record<PropertyKey, never>
        Returns: {
          created_at: string
          id: string
          report_type: string
          status: string
          updated_at: string
        }[]
      }
      get_or_create_direct_conversation: {
        Args: { p_other_user: string }
        Returns: string
      }
      has_role: {
        Args: {
          _role: Database["public"]["Enums"]["app_role"]
          _user_id: string
        }
        Returns: boolean
      }
      increment_story_views: {
        Args: { p_story_id: string }
        Returns: undefined
      }
      is_conversation_participant: {
        Args: { p_conversation_id: string; p_user_id: string }
        Returns: boolean
      }
      is_group_admin: {
        Args: { p_group: string; p_user: string }
        Returns: boolean
      }
      request_notification_push_drain: {
        Args: Record<PropertyKey, never>
        Returns: undefined
      }
      revert_expired_nitro_trials: {
        Args: Record<PropertyKey, never>
        Returns: undefined
      }
      set_circle_post_pin: {
        Args: { p_pinned: boolean; p_post_id: string }
        Returns: boolean
      }
      transition_call_invite: {
        Args: {
          p_answer?: Json
          p_duration?: number
          p_id: string
          p_status: string
        }
        Returns: {
          answer: Json | null
          call_type: string
          caller_id: string
          conversation_id: string
          created_at: string
          duration: number | null
          expires_at: string
          id: string
          offer: Json | null
          receiver_id: string
          status: string
          updated_at: string
        }
        SetofOptions: {
          from: "*"
          to: "call_invites"
          isOneToOne: true
          isSetofReturn: false
        }
      }
    }
    Enums: {
      app_role: "admin" | "moderator" | "user" | "advisor" | "support" | "COO"
    }
    CompositeTypes: {
      [_ in never]: never
    }
  }
}

type DatabaseWithoutInternals = Omit<Database, "__InternalSupabase">

type DefaultSchema = DatabaseWithoutInternals[Extract<keyof Database, "public">]

export type Tables<
  DefaultSchemaTableNameOrOptions extends
    | keyof (DefaultSchema["Tables"] & DefaultSchema["Views"])
    | { schema: keyof DatabaseWithoutInternals },
  TableName extends (DefaultSchemaTableNameOrOptions extends {
    schema: keyof DatabaseWithoutInternals
  }
    ? keyof (DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"] &
        DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Views"])
    : never) = never,
> = DefaultSchemaTableNameOrOptions extends {
  schema: keyof DatabaseWithoutInternals
}
  ? (DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"] &
      DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Views"])[TableName] extends {
      Row: infer R
    }
    ? R
    : never
  : DefaultSchemaTableNameOrOptions extends keyof (DefaultSchema["Tables"] &
        DefaultSchema["Views"])
    ? (DefaultSchema["Tables"] &
        DefaultSchema["Views"])[DefaultSchemaTableNameOrOptions] extends {
        Row: infer R
      }
      ? R
      : never
    : never

export type TablesInsert<
  DefaultSchemaTableNameOrOptions extends
    | keyof DefaultSchema["Tables"]
    | { schema: keyof DatabaseWithoutInternals },
  TableName extends (DefaultSchemaTableNameOrOptions extends {
    schema: keyof DatabaseWithoutInternals
  }
    ? keyof DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"]
    : never) = never,
> = DefaultSchemaTableNameOrOptions extends {
  schema: keyof DatabaseWithoutInternals
}
  ? DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"][TableName] extends {
      Insert: infer I
    }
    ? I
    : never
  : DefaultSchemaTableNameOrOptions extends keyof DefaultSchema["Tables"]
    ? DefaultSchema["Tables"][DefaultSchemaTableNameOrOptions] extends {
        Insert: infer I
      }
      ? I
      : never
    : never

export type TablesUpdate<
  DefaultSchemaTableNameOrOptions extends
    | keyof DefaultSchema["Tables"]
    | { schema: keyof DatabaseWithoutInternals },
  TableName extends (DefaultSchemaTableNameOrOptions extends {
    schema: keyof DatabaseWithoutInternals
  }
    ? keyof DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"]
    : never) = never,
> = DefaultSchemaTableNameOrOptions extends {
  schema: keyof DatabaseWithoutInternals
}
  ? DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"][TableName] extends {
      Update: infer U
    }
    ? U
    : never
  : DefaultSchemaTableNameOrOptions extends keyof DefaultSchema["Tables"]
    ? DefaultSchema["Tables"][DefaultSchemaTableNameOrOptions] extends {
        Update: infer U
      }
      ? U
      : never
    : never

export type Enums<
  DefaultSchemaEnumNameOrOptions extends
    | keyof DefaultSchema["Enums"]
    | { schema: keyof DatabaseWithoutInternals },
  EnumName extends (DefaultSchemaEnumNameOrOptions extends {
    schema: keyof DatabaseWithoutInternals
  }
    ? keyof DatabaseWithoutInternals[DefaultSchemaEnumNameOrOptions["schema"]]["Enums"]
    : never) = never,
> = DefaultSchemaEnumNameOrOptions extends {
  schema: keyof DatabaseWithoutInternals
}
  ? DatabaseWithoutInternals[DefaultSchemaEnumNameOrOptions["schema"]]["Enums"][EnumName]
  : DefaultSchemaEnumNameOrOptions extends keyof DefaultSchema["Enums"]
    ? DefaultSchema["Enums"][DefaultSchemaEnumNameOrOptions]
    : never

export type CompositeTypes<
  PublicCompositeTypeNameOrOptions extends
    | keyof DefaultSchema["CompositeTypes"]
    | { schema: keyof DatabaseWithoutInternals },
  CompositeTypeName extends (PublicCompositeTypeNameOrOptions extends {
    schema: keyof DatabaseWithoutInternals
  }
    ? keyof DatabaseWithoutInternals[PublicCompositeTypeNameOrOptions["schema"]]["CompositeTypes"]
    : never) = never,
> = PublicCompositeTypeNameOrOptions extends {
  schema: keyof DatabaseWithoutInternals
}
  ? DatabaseWithoutInternals[PublicCompositeTypeNameOrOptions["schema"]]["CompositeTypes"][CompositeTypeName]
  : PublicCompositeTypeNameOrOptions extends keyof DefaultSchema["CompositeTypes"]
    ? DefaultSchema["CompositeTypes"][PublicCompositeTypeNameOrOptions]
    : never

export const Constants = {
  public: {
    Enums: {
      app_role: ["admin", "moderator", "user", "advisor", "support", "COO"],
    },
  },
} as const
